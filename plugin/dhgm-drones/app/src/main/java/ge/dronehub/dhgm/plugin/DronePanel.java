package ge.dronehub.dhgm.plugin;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.atak.plugins.impl.PluginLayoutInflater;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.coremap.log.Log;
import com.atakmap.coremap.maps.coords.GeoPoint;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * დრონების პანელის კონტროლერი — bridge-ის JSON ხაზებს აპარსავს და თითო დრონზე
 * ცოცხალ ბარათს ხატავს (callsign, სიმაღლე, სიჩქარე, ბატარეა, რეჟიმი, GPS, მანძილი/აზიმუტი).
 * ბარათზე tap → რუკაზე ცენტრირება + follow toggle. Follow → რუკა დრონს მიჰყვება.
 * stale/lost დრონი ინარჩუნებს ბოლო კოორდინატებს და trail-ს.
 *
 * <p>Thread მოდელი: public მეთოდებ ნებისმიერ thread-იდან გამოძახდებიან; JSON პარსინგი
 * ხდება caller (reader) thread-ზე, ხოლო state/UI-ცვლილება main {@link Handler}-ზე ხდება.
 *
 * <p>Session: ყოველ (ხელახლა) დაკავშირება ახალ session id-ს იღებს; ძველ კლიენტის
 * დაგვიანებულ ხაზებ/state-ებ ({@code session != current}) იგნორირდება.
 */
public class DronePanel {

    private static final String TAG = "DhgmDronePanel";

    // DroneHub პალიტრა — colors.xml-იდან იტვირთება (single source).
    private final int C_OK;     // dhgm_accent_green
    private final int C_WARN;   // dhgm_warning (ნარინჯისფერი)
    private final int C_CRIT;   // dhgm_danger (წითელი)
    private final int C_MUTED;  // dhgm_text_disabled (stale/უცნობი)

    private static final long STALE_TICK_MS = 2000L;
    private static final long MAP_TOUCH_PAUSE_MS = 4000L;
    private static final long ALERT_INTERVAL_MS = 20000L;

    private final Context pluginContext;
    private final View panelView;
    private final MapView mapView;
    private final TextView statusView;
    private final LinearLayout listView;
    private final TextView emptyView;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // sysid → (telemetry, card view) — LinkedHashMap რომ რიგი შენარჩუნდეს
    private final Map<Integer, DroneTelemetry> drones = new LinkedHashMap<>();
    private final Map<Integer, View> cards = new LinkedHashMap<>();
    private final Map<Integer, Long> lastAlertMs = new HashMap<>();

    private int followSysid = -1;  // -1 = follow გამორთული
    private int session = 0;       // მხოლოდ main thread-ზე
    private boolean ticking = false;
    private volatile long lastMapTouchMs = 0L;
    private final DroneTrails trails;
    /** ტელემეტრიის დაკარგვის alert — ერთხელ თითო დაკარგვაზე. მხოლოდ main thread. */
    private final LinkLossTracker linkLoss = new LinkLossTracker();
    /** ერთი ToneGenerator მთელ panel-ზე (native AudioTrack); dispose-ზე release. */
    private ToneGenerator alertTone;
    /** dispose-ზე MapView-იდან მოსახსნელად (თორემ plugin reload-ზე panel-ი leak-დება). */
    private final View.OnTouchListener mapTouchListener = (v, event) -> {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            lastMapTouchMs = System.currentTimeMillis();
        }
        return false;
    };

    // DroneHub top-down მარკერის ხატულა — ერთხელ იგება, ყველა დრონისთვის საერთო.
    private com.atakmap.coremap.maps.assets.Icon droneIcon;

    private static class DroneViewHolder {
        final TextView callsign;
        final TextView battery;
        final TextView altspeed;
        final TextView range;
        final TextView modegps;
        final TextView alertBanner;
        final View dot;
        final Button btnDropPin;
        final Button btnCopyCoords;
        final Button btnDismiss;

        DroneViewHolder(View card) {
            this.callsign = card.findViewById(R.id.dhgm_card_callsign);
            this.battery = card.findViewById(R.id.dhgm_card_battery);
            this.altspeed = card.findViewById(R.id.dhgm_card_altspeed);
            this.range = card.findViewById(R.id.dhgm_card_range);
            this.modegps = card.findViewById(R.id.dhgm_card_modegps);
            this.alertBanner = card.findViewById(R.id.dhgm_card_alert_banner);
            this.dot = card.findViewById(R.id.dhgm_card_status_dot);
            this.btnDropPin = card.findViewById(R.id.dhgm_btn_drop_pin);
            this.btnCopyCoords = card.findViewById(R.id.dhgm_btn_copy_coords);
            this.btnDismiss = card.findViewById(R.id.dhgm_btn_dismiss);
        }
    }

    private final Runnable staleTicker = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            for (Map.Entry<Integer, DroneTelemetry> e : drones.entrySet()) {
                DroneTelemetry t = e.getValue();
                if (t.isStale(now)) {
                    notifyLinkLost(t);
                }
                View card = cards.get(e.getKey());
                if (card != null) bindCard(card, t);
            }
            if (ticking) ui.postDelayed(this, STALE_TICK_MS);
        }
    };

    @SuppressWarnings("deprecation")
    public DronePanel(Context pluginContext, View panelView, MapView mapView) {
        this.pluginContext = pluginContext;
        android.content.res.Resources res = pluginContext.getResources();
        this.C_OK = res.getColor(R.color.dhgm_accent_green);
        this.C_WARN = res.getColor(R.color.dhgm_warning);
        this.C_CRIT = res.getColor(R.color.dhgm_danger);
        this.C_MUTED = res.getColor(R.color.dhgm_text_disabled);
        this.panelView = panelView;
        this.mapView = mapView;
        this.statusView = panelView.findViewById(R.id.dhgm_bridge_status);
        this.listView = panelView.findViewById(R.id.dhgm_drone_list);
        this.emptyView = new TextView(pluginContext);
        this.emptyView.setTextColor(C_MUTED);
        this.emptyView.setTextSize(13);
        this.emptyView.setText(pluginContext.getString(R.string.dhgm_no_drones));
        this.trails = new DroneTrails(pluginContext, mapView);

        if (mapView != null) {
            try {
                mapView.addOnTouchListener(mapTouchListener);
            } catch (Throwable t) {
                Log.w(TAG, "failed to attach map touch listener: " + t.getMessage());
            }
        }

        showEmpty(true);
    }

    /**
     * bridge-ის ერთი ხაზი (newline-delimited JSON).
     * JSON პარსინგი ხდება caller (reader) thread-ზე, რათა main UI thread არ დაიტვირთოს.
     */
    public void onBridgeLine(final int sessionId, final String line) {
        if (sessionId != session) return;
        try {
            final JSONObject o = new JSONObject(line);
            final String type = o.optString("type");
            final DroneTelemetry telemetry = "telemetry".equals(type) ? DroneTelemetry.fromJson(o) : null;
            final int goneSysid = "drone_gone".equals(type) ? o.optInt("sysid", -1) : -1;

            ui.post(() -> {
                if (sessionId != session) return;
                handleParsed(type, telemetry, goneSysid);
            });
        } catch (Exception e) {
            Log.d(TAG, "bad bridge line: " + e.getMessage());
        }
    }

    /** ახალ session-ის დაწყება — ვუკავშირდები host:port…. */
    public void setConnecting(final int sessionId, final String hostPort) {
        ui.post(() -> {
            session = sessionId;
            markAllDronesDisconnected(false);  // მომხმარებლის ხელახლა დაკავშირება — alert-ის გარეშე
            statusView.setText(pluginContext.getString(R.string.dhgm_connecting, hostPort));
            statusView.setTextColor(C_WARN);
            startTicker();
        });
    }

    /** {@link BridgeTcpClient} state → სტატუს-ხაზი. */
    public void onClientState(final int sessionId, final BridgeTcpClient.State state,
                              final String detail, final long retryInMs) {
        ui.post(() -> {
            if (sessionId != session) return;
            switch (state) {
                case CONNECTING:
                    break;
                case CONNECTED:
                    refreshStatus();
                    break;
                case DISCONNECTED:
                    // ბარათების წაშლის ნაცვლად ვნიშნავთ კავშირგაწყვეტილად (ბოლო კოორდინატების შენარჩუნება)
                    markAllDronesDisconnected(true);
                    statusView.setText(pluginContext.getString(R.string.dhgm_bridge_retrying,
                            detail == null ? "—" : detail,
                            Math.max(1L, (retryInMs + 999L) / 1000L)));
                    statusView.setTextColor(C_CRIT);
                    break;
                default:
                    break;
            }
        });
    }

    /** host ცარიელია — კავშირი არ იწყება. */
    public void setIdle(final int sessionId, final int messageRes) {
        ui.post(() -> {
            session = sessionId;
            markAllDronesDisconnected(false);
            stopTicker();
            statusView.setText(messageRes);
            statusView.setTextColor(C_MUTED);
        });
    }

    /** plugin unload: ticker-ის შეჩერება + trail-ების/group-ის მოცილება რუკიდან. */
    public void dispose() {
        ui.post(() -> {
            session = -1;
            stopTicker();
            clearDrones();
            trails.dispose();
            if (mapView != null) {
                try {
                    mapView.removeOnTouchListener(mapTouchListener);
                } catch (Throwable t) {
                    Log.w(TAG, "failed to remove map touch listener: " + t.getMessage());
                }
            }
            if (alertTone != null) {
                alertTone.release();
                alertTone = null;
            }
        });
    }

    private void clearDrones() {
        followSysid = -1;
        linkLoss.clear();
        drones.clear();
        listView.removeAllViews();
        cards.clear();
        trails.clearAll();
        showEmpty(true);
    }

    /**
     * @param alert true — კავშირი თავად გაწყდა (alert); false — მომხმარებელმა შეცვალა
     *              მისამართი/გათიშა (alert-ის გარეშე).
     */
    private void markAllDronesDisconnected(boolean alert) {
        for (Map.Entry<Integer, DroneTelemetry> e : drones.entrySet()) {
            DroneTelemetry t = e.getValue();
            t.lost = true;
            if (alert) {
                notifyLinkLost(t);
            } else {
                linkLoss.suppress(t.sysid);
            }
            View card = cards.get(e.getKey());
            if (card != null) bindCard(card, t);
        }
    }

    private void handleParsed(String type, DroneTelemetry t, int goneSysid) {
        if ("telemetry".equals(type) && t != null) {
            upsert(t);
        } else if ("drone_gone".equals(type) && goneSysid > 0) {
            markDroneLost(goneSysid);
        }
        refreshStatus();
    }

    private void upsert(DroneTelemetry t) {
        t.lost = false;
        linkLoss.onFresh(t.sysid);
        drones.put(t.sysid, t);
        View card = cards.get(t.sysid);
        if (card == null) {
            card = PluginLayoutInflater.inflate(pluginContext, R.layout.drone_card, null);
            final int sysid = t.sysid;
            card.setOnClickListener(v -> onCardTap(sysid));
            cards.put(t.sysid, card);
            listView.addView(card);
            showEmpty(false);
        }
        bindCard(card, t);
        styleMarker(t);                           // CoT მარკერს DroneHub ხატულა + heading
        trails.addPoint(t.sysid, t.lat, t.lon);   // კონტროლირებადი breadcrumb trail

        checkAlerts(t);

        // follow — რუკა მიჰყვება არჩეულ დრონს (თუ მომხმარებელს რუკა ახლახან არ გაუწევია)
        if (t.sysid == followSysid && !t.lost) {
            if (System.currentTimeMillis() - lastMapTouchMs > MAP_TOUCH_PAUSE_MS) {
                centerOn(t);
            }
        }
    }

    private void markDroneLost(int sysid) {
        DroneTelemetry t = drones.get(sysid);
        if (t != null) {
            t.lost = true;
            notifyLinkLost(t);
            View card = cards.get(sysid);
            if (card != null) bindCard(card, t);
        }
    }

    private void removeDrone(int sysid) {
        drones.remove(sysid);
        linkLoss.remove(sysid);
        View card = cards.remove(sysid);
        if (card != null) listView.removeView(card);
        if (sysid == followSysid) followSysid = -1;
        trails.remove(sysid);
        if (cards.isEmpty()) showEmpty(true);
    }

    /** ბარათზე tap: რუკაზე ცენტრირება + follow toggle (მეორე tap → follow off). */
    private void onCardTap(int sysid) {
        DroneTelemetry t = drones.get(sysid);
        if (t == null) return;
        centerOn(t);
        followSysid = (followSysid == sysid) ? -1 : sysid;
        // ყველა ბარათის follow-ვიზუალის განახლება
        for (Map.Entry<Integer, DroneTelemetry> e : drones.entrySet()) {
            View card = cards.get(e.getKey());
            if (card != null) bindCard(card, e.getValue());
        }
    }

    /** რუკა დრონზე — უპირატესად CoT მარკერზე (DHGM.&lt;sysid&gt;, პანელ↔რუკა სინქრონი). */
    private void centerOn(DroneTelemetry t) {
        try {
            if (mapView == null) return;
            GeoPoint target = new GeoPoint(t.lat, t.lon);
            com.atakmap.android.maps.MapItem mi =
                    mapView.getRootGroup().deepFindUID("DHGM." + t.sysid);
            if (mi instanceof com.atakmap.android.maps.PointMapItem) {
                GeoPoint p = ((com.atakmap.android.maps.PointMapItem) mi).getPoint();
                if (p != null) target = p;
            }
            mapView.getMapController().panTo(target, true);
        } catch (Exception e) {
            Log.w(TAG, "panTo failed: " + e.getMessage());
        }
    }

    private void styleMarker(DroneTelemetry t) {
        try {
            if (mapView == null) return;
            com.atakmap.android.maps.MapItem mi =
                    mapView.getRootGroup().deepFindUID("DHGM." + t.sysid);
            if (!(mi instanceof com.atakmap.android.maps.Marker)) return;
            com.atakmap.android.maps.Marker m = (com.atakmap.android.maps.Marker) mi;
            if (m.getMetaBoolean("adapt_marker_icon", true)) {
                if (droneIcon == null) {
                    String uri = "android.resource://" + pluginContext.getPackageName()
                            + "/" + R.drawable.ic_drone_marker;
                    droneIcon = new com.atakmap.coremap.maps.assets.Icon.Builder()
                            .setImageUri(com.atakmap.coremap.maps.assets.Icon.STATE_DEFAULT, uri)
                            .setAnchor(com.atakmap.coremap.maps.assets.Icon.ANCHOR_CENTER,
                                       com.atakmap.coremap.maps.assets.Icon.ANCHOR_CENTER)
                            .build();
                }
                m.setMetaBoolean("adapt_marker_icon", false);
                m.setIcon(droneIcon);
                m.setStyle(m.getStyle()
                        | com.atakmap.android.maps.Marker.STYLE_ROTATE_HEADING_NOARROW_MASK
                        | com.atakmap.android.maps.Marker.STYLE_SMOOTH_ROTATION_MASK);
            }
            m.setTrack(t.courseDeg, t.speedMps);
        } catch (Exception e) {
            Log.w(TAG, "styleMarker failed: " + e.getMessage());
        }
    }

    private void checkAlerts(DroneTelemetry t) {
        if (t.lost) return;
        long now = System.currentTimeMillis();
        Long last = lastAlertMs.get(t.sysid);
        if (last != null && now - last < ALERT_INTERVAL_MS) {
            return;
        }
        if (t.isCriticalBattery() || t.isCriticalRc() || t.isEmergencyMode()) {
            triggerAlertSoundAndHaptic();
            lastAlertMs.put(t.sysid, now);
        }
    }

    /** ტელემეტრია/კავშირი დაიკარგა — ხმა+ვიბრაცია ერთხელ თითო დაკარგვაზე. */
    private void notifyLinkLost(DroneTelemetry t) {
        if (linkLoss.onLost(t.sysid)) {
            Log.d(TAG, "telemetry lost: " + t.callsign);
            triggerAlertSoundAndHaptic();
        }
    }

    private void triggerAlertSoundAndHaptic() {
        try {
            if (alertTone == null) {
                alertTone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85);
            }
            alertTone.startTone(ToneGenerator.TONE_PROP_BEEP2, 250);
        } catch (Throwable e) {
            // ToneGenerator-ის შექმნა შეიძლება ჩავარდეს (audio რესურსი არ არის) — შემდეგ ჯერზე ხელახლა
            Log.w(TAG, "alert tone failed: " + e.getMessage());
            if (alertTone != null) {
                alertTone.release();
                alertTone = null;
            }
        }
        try {
            Vibrator vib = (Vibrator) pluginContext.getSystemService(Context.VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(250);
            }
        } catch (Throwable ignored) {}
    }

    private String formatRangeAndBearing(DroneTelemetry t) {
        if (mapView == null) return null;
        try {
            // მხოლოდ მოწყობილობის რეალური მდებარეობიდან. ადრე GPS-ის გარეშე რუკის ცენტრი
            // (mapView.getPoint()) „შენგან" მანძილად ჩანდა — ცრუ მანძილი/აზიმუტი.
            final GeoPoint self = selfLocation();
            if (self == null) return null;
            GeoPoint dronePoint = new GeoPoint(t.lat, t.lon);
            double distM = self.distanceTo(dronePoint);
            double bearing = (self.bearingTo(dronePoint) + 360.0) % 360.0;
            String distStr = distM >= 1000.0
                    ? String.format(Locale.US, "%.1f km", distM / 1000.0)
                    : String.format(Locale.US, "%.0f m", distM);
            String bearingStr = String.format(Locale.US, "%03.0f°", bearing);
            return pluginContext.getString(R.string.dhgm_card_range, distStr, bearingStr);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * მოწყობილობის მდებარეობა ან null. ATAK self marker-ს ZERO_POINT-ზე ქმნის და რუკაზე
     * (group-ში) მხოლოდ პირველი location-ის შემდეგ სვამს.
     */
    private GeoPoint selfLocation() {
        Marker selfMarker = mapView.getSelfMarker();
        if (selfMarker == null || selfMarker.getGroup() == null) return null;
        GeoPoint p = selfMarker.getPoint();
        if (p == null || !p.isValid()) return null;
        if (p.getLatitude() == 0.0 && p.getLongitude() == 0.0) return null;
        return p;
    }

    private void dropPinAtDrone(DroneTelemetry t) {
        try {
            if (mapView == null) return;
            String uid = UUID.randomUUID().toString();
            Marker pin = new Marker(new GeoPoint(t.lat, t.lon), uid);
            pin.setTitle(t.callsign + " " + String.format(Locale.US, "%.0fm", t.altAglM != null ? t.altAglM : 0.0));
            pin.setType("b-m-p-s-p-loc");
            mapView.getRootGroup().addItem(pin);
            Toast.makeText(pluginContext,
                    pluginContext.getString(R.string.dhgm_pin_placed, t.callsign, t.lat, t.lon),
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.w(TAG, "dropPin failed: " + e.getMessage());
        }
    }

    private void copyCoords(DroneTelemetry t) {
        try {
            String text = String.format(Locale.US, "%.6f, %.6f", t.lat, t.lon);
            ClipboardManager cm = (ClipboardManager) pluginContext.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Coordinates", text));
            }
            Toast.makeText(pluginContext,
                    pluginContext.getString(R.string.dhgm_coords_copied, t.lat, t.lon),
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.w(TAG, "copyCoords failed: " + e.getMessage());
        }
    }

    private void bindCard(View card, DroneTelemetry t) {
        DroneViewHolder vh = (DroneViewHolder) card.getTag();
        if (vh == null) {
            vh = new DroneViewHolder(card);
            card.setTag(vh);
        }

        boolean followed = t.sysid == followSysid;
        boolean stale = t.isStale(System.currentTimeMillis());

        String title = followed ? "▶ " + t.callsign : t.callsign;
        if (stale || t.lost) {
            title += " (" + pluginContext.getString(R.string.dhgm_card_lost_status) + ")";
        }
        vh.callsign.setText(title);
        card.setBackgroundResource(followed ? R.drawable.bg_card_follow : R.drawable.bg_card);

        // ბატარეა
        if (t.batteryPct != null) {
            vh.battery.setText(t.batteryPct + "%");
            vh.battery.setTextColor(batteryColor(t.batteryLevel()));
        } else {
            vh.battery.setText(R.string.dhgm_batt_unknown);
            vh.battery.setTextColor(C_MUTED);
        }

        // გაფრთხილების ბანერი
        if (!stale && !t.lost) {
            if (t.isCriticalBattery()) {
                vh.alertBanner.setText(pluginContext.getString(R.string.dhgm_alert_low_batt, t.batteryPct));
                vh.alertBanner.setVisibility(View.VISIBLE);
            } else if (t.isCriticalRc()) {
                vh.alertBanner.setText(pluginContext.getString(R.string.dhgm_alert_low_rc, t.rcRssiPct));
                vh.alertBanner.setVisibility(View.VISIBLE);
            } else if (t.isEmergencyMode()) {
                vh.alertBanner.setText(pluginContext.getString(R.string.dhgm_alert_mode, t.flightMode));
                vh.alertBanner.setVisibility(View.VISIBLE);
            } else {
                vh.alertBanner.setVisibility(View.GONE);
            }
        } else {
            vh.alertBanner.setVisibility(View.GONE);
        }

        // სიმაღლე და სიჩქარე
        String alt = t.altAglM != null
                ? String.format(Locale.US, "%.0f m AGL", t.altAglM)
                : (t.altMslM != null ? String.format(Locale.US, "%.0f m MSL", t.altMslM) : "— m");
        vh.altspeed.setText(pluginContext.getString(
                R.string.dhgm_card_altspeed, alt, t.speedMps, t.courseDeg));

        // მანძილი/აზიმუტი ან ბოლო კოორდინატები
        if (stale || t.lost) {
            long agoSec = Math.max(1L, (System.currentTimeMillis() - t.rxAtMs) / 1000L);
            vh.range.setText(pluginContext.getString(R.string.dhgm_card_lost_coords, t.lat, t.lon, (int) agoSec));
            vh.range.setTextColor(C_WARN);
            vh.range.setVisibility(View.VISIBLE);
        } else {
            String rangeText = formatRangeAndBearing(t);
            if (rangeText != null) {
                vh.range.setText(rangeText);
                vh.range.setVisibility(View.VISIBLE);
            } else {
                vh.range.setVisibility(View.GONE);
            }
            vh.range.setTextColor(resColor(R.color.dhgm_telemetry));
        }

        // რეჟიმი / GPS
        String extra = t.satellites != null ? " (" + t.satellites + ")" : "";
        if (t.rssiDbm != null) extra += " · RSSI " + t.rssiDbm + "dBm";
        String rc = t.rcLinkLabel();
        if (rc != null) extra += " · " + rc;
        String mode = t.flightMode == null || t.flightMode.isEmpty() ? "—" : t.flightMode;
        String gps = t.gpsFix == null || t.gpsFix.isEmpty() ? "—" : t.gpsFix;
        vh.modegps.setText(pluginContext.getString(R.string.dhgm_card_modegps, mode, gps, extra));

        // სტატუს-წერტილი
        android.graphics.drawable.Drawable dotBg = vh.dot.getBackground();
        int dotColor = (stale || t.lost) ? C_MUTED : C_OK;
        if (dotBg instanceof android.graphics.drawable.GradientDrawable) {
            ((android.graphics.drawable.GradientDrawable) dotBg.mutate()).setColor(dotColor);
        } else {
            vh.dot.setBackgroundColor(dotColor);
        }

        // ღილაკები
        vh.btnDropPin.setOnClickListener(v -> dropPinAtDrone(t));
        vh.btnCopyCoords.setOnClickListener(v -> copyCoords(t));
        if (stale || t.lost) {
            vh.btnDismiss.setVisibility(View.VISIBLE);
            vh.btnDismiss.setOnClickListener(v -> removeDrone(t.sysid));
        } else {
            vh.btnDismiss.setVisibility(View.GONE);
        }
    }

    private int resColor(int resId) {
        try {
            return pluginContext.getResources().getColor(resId);
        } catch (Throwable t) {
            return C_MUTED;
        }
    }

    private void refreshStatus() {
        if (drones.isEmpty()) {
            statusView.setText(R.string.dhgm_bridge_waiting);
            statusView.setTextColor(C_OK);
        } else {
            statusView.setText(pluginContext.getString(
                    R.string.dhgm_bridge_connected, drones.size()));
            statusView.setTextColor(C_OK);
        }
    }

    private int batteryColor(int level) {
        switch (level) {
            case 2: return C_OK;
            case 1: return C_WARN;
            case 0: return C_CRIT;
            default: return C_MUTED;
        }
    }

    private void showEmpty(boolean empty) {
        if (empty) {
            if (emptyView.getParent() == null) listView.addView(emptyView);
        } else {
            if (emptyView.getParent() != null) listView.removeView(emptyView);
        }
    }

    private void startTicker() {
        if (!ticking) {
            ticking = true;
            ui.postDelayed(staleTicker, STALE_TICK_MS);
        }
    }

    private void stopTicker() {
        ticking = false;
        ui.removeCallbacks(staleTicker);
    }
}
