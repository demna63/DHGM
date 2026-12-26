package ge.dronehub.dhgm.plugin;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.DhcpInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.atak.plugins.impl.PluginLayoutInflater;
import com.atakmap.android.dropdown.DropDown;
import com.atakmap.android.dropdown.DropDownReceiver;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.log.Log;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * დრონების პანელი — bridge TCP-ს უსმენს და ცოცხალ ტელემეტრიას ბარათებად ხატავს
 * {@link DronePanel}-ის მეშვეობით.
 *
 * <p>კავშირის lifecycle = <b>plugin-ის lifecycle</b> (არა dropdown-ის): შენახულ host-ზე
 * plugin-ის ჩატვირთვისას ავტომატურად უკავშირდება და dropdown-ის დახურვის შემდეგაც
 * ფონზე მუშაობს (follow, marker heading, trail). კავშირი მხოლოდ {@link #disposeImpl()}-ზე
 * ან „დაკავშირება" ღილაკზე (ახალ host) წყდება.
 *
 * <p>მხარს უჭერს LAN auto-discovery-ს: CoT multicast (239.2.3.1:6969) და Gateway სკანირებით.
 */
public class DhgmDronesDropDownReceiver extends DropDownReceiver
        implements DropDown.OnStateListener {

    private static final String TAG = "DhgmDronesDropDown";

    public static final String SHOW_DRONES =
            "ge.dronehub.dhgm.plugin.SHOW_DRONES";

    private static final String PREF_HOST = "dhgm_bridge_host";

    private final Context pluginContext;
    private final View panelView;
    private final DronePanel panel;
    private final SharedPreferences prefs;
    private final EditText hostInput;
    private final TextView connTcp;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private BridgeTcpClient bridgeClient;
    private int sessionCounter = 0;  // მხოლოდ main thread-ზე
    /** discovery thread ერთდროულად მხოლოდ ერთია (flag background thread-იდანაც იცვლება). */
    private final AtomicBoolean discovering = new AtomicBoolean(false);
    /** disposeImpl-ის შემდეგ discovery-ის შედეგი ახალ კავშირს აღარ ქმნის. */
    private volatile boolean disposed = false;

    public DhgmDronesDropDownReceiver(final MapView mapView, final Context context) {
        super(mapView);
        this.pluginContext = context;
        this.prefs = PreferenceManager.getDefaultSharedPreferences(mapView.getContext());
        panelView = PluginLayoutInflater.inflate(context, R.layout.drone_panel, null);
        panel = new DronePanel(context, panelView, mapView);

        final String saved = prefs.getString(PREF_HOST, "");
        hostInput = panelView.findViewById(R.id.dhgm_host_input);
        hostInput.setText(saved);

        connTcp = panelView.findViewById(R.id.dhgm_conn_tcp);

        Button connectBtn = panelView.findViewById(R.id.dhgm_connect_btn);
        connectBtn.setOnClickListener(v -> connectTo(hostInput.getText().toString()));

        Button autoBtn = panelView.findViewById(R.id.dhgm_autodetect_btn);
        if (autoBtn != null) {
            autoBtn.setOnClickListener(v -> startAutoDiscovery(true));
        }

        // ფონური კავშირი plugin-ის ჩატვირთვისთანავე (შენახულ host-ზე).
        if (saved != null && !saved.trim().isEmpty()) {
            connectTo(saved);
        } else {
            // თუ host ჯერ არ არის მითითებული, გავუშვათ ფონური auto-discovery
            startAutoDiscovery(false);
        }
    }

    /** (ხელახლა) დაკავშირება; ცარიელ host → idle სტატუსი, კავშირის გარეშე. */
    private void connectTo(String text) {
        if (bridgeClient != null) {
            bridgeClient.disconnect();
            bridgeClient = null;
        }
        final int sessionId = ++sessionCounter;
        final HostPortParser.HostPort hp = HostPortParser.parse(text);
        if (hp == null) {
            prefs.edit().remove(PREF_HOST).apply();
            connTcp.setText(pluginContext.getString(R.string.dhgm_conn_tcp, "—"));
            panel.setIdle(sessionId, R.string.dhgm_host_required);
            return;
        }
        final String normalized = hp.toString();
        prefs.edit().putString(PREF_HOST, normalized).apply();
        hostInput.setText(normalized);
        connTcp.setText(pluginContext.getString(R.string.dhgm_conn_tcp, normalized));

        panel.setConnecting(sessionId, normalized);
        bridgeClient = new BridgeTcpClient(hp.host, hp.port, new BridgeTcpClient.Listener() {
            @Override
            public void onLine(String line) {
                panel.onBridgeLine(sessionId, line);
            }

            @Override
            public void onStateChanged(BridgeTcpClient.State state, String detail, long retryInMs) {
                panel.onClientState(sessionId, state, detail, retryInMs);
                if (state == BridgeTcpClient.State.CONNECTED && !normalized.equals(detail)) {
                    ui.post(() -> adoptAddress(sessionId, detail));
                }
            }
        });
        bridgeClient.connect();
        Log.d(TAG, "connecting to " + normalized);
    }

    /** წყარომ მეორე ცნობილ პორტზე უპასუხა — ეს მისამართი ჩანს და ინახება. */
    private void adoptAddress(int sessionId, String address) {
        if (sessionId != sessionCounter || bridgeClient == null) return;
        prefs.edit().putString(PREF_HOST, address).apply();
        connTcp.setText(pluginContext.getString(R.string.dhgm_conn_tcp, address));
        if (!hostInput.hasFocus()) {
            hostInput.setText(address);
        }
    }

    /**
     * GCS / Bridge-ის ავტო-აღმოჩენა ქსელში.
     * 1. უსმენს CoT multicast (239.2.3.1:6969) და იჭერს გამომგზავნის IP-ს.
     * 2. Fallback: ამოწმებს Wi-Fi Gateway-ს ცნობილ პორტებზე (8790, 14550).
     */
    private void startAutoDiscovery(final boolean userInitiated) {
        if (!discovering.compareAndSet(false, true)) return;
        // თუ discovery-ის დროს მომხმარებელმა ხელით დააკავშირა (connectTo → sessionCounter++),
        // დაგვიანებულ შედეგი მის არჩევანს აღარ გადაწერს.
        final int startedAtSession = sessionCounter;
        if (userInitiated) {
            connTcp.setText(pluginContext.getString(R.string.dhgm_autodetect_searching));
            Toast.makeText(pluginContext, pluginContext.getString(R.string.dhgm_autodetect_searching), Toast.LENGTH_SHORT).show();
        }

        new Thread(() -> {
            String found = null;
            try {
                found = probeNetworkForBridge();
            } finally {
                discovering.set(false);
            }
            final String result = found;
            ui.post(() -> {
                if (disposed || sessionCounter != startedAtSession) {
                    Log.d(TAG, "discovery result ignored (disposed or manual connect): " + result);
                    return;
                }
                if (result != null) {
                    hostInput.setText(result);
                    if (userInitiated) {
                        Toast.makeText(pluginContext,
                                pluginContext.getString(R.string.dhgm_autodetect_found, result),
                                Toast.LENGTH_SHORT).show();
                    }
                    connectTo(result);
                } else if (userInitiated) {
                    Toast.makeText(pluginContext,
                            pluginContext.getString(R.string.dhgm_autodetect_not_found),
                            Toast.LENGTH_LONG).show();
                    String curr = hostInput.getText().toString().trim();
                    connTcp.setText(pluginContext.getString(R.string.dhgm_conn_tcp, curr.isEmpty() ? "—" : curr));
                }
            });
        }, "dhgm-autodiscover").start();
    }

    private String probeNetworkForBridge() {
        // 1. CoT multicast მოსმენა 239.2.3.1:6969
        MulticastSocket ms = null;
        try {
            ms = new MulticastSocket(6969);
            ms.setReuseAddress(true);
            InetAddress group = InetAddress.getByName("239.2.3.1");
            ms.joinGroup(group);
            ms.setSoTimeout(1600); // 1.6 წამი — საკმარისია 1 Hz პაკეტის დასაჭერად
            byte[] buf = new byte[4096];
            long deadline = System.currentTimeMillis() + 1600L;
            while (System.currentTimeMillis() < deadline) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                ms.receive(packet);
                String data = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                String address = CotDiscovery.bridgeAddress(
                        data, packet.getAddress().getHostAddress());
                if (address != null) {
                    return address;
                }
            }
        } catch (Throwable e) {
            Log.d(TAG, "mcast probe: " + e.getMessage());
        } finally {
            if (ms != null) {
                try { ms.close(); } catch (Exception ignored) {}
            }
        }

        // 2. Wi-Fi Gateway fallback
        try {
            WifiManager wm = (WifiManager) pluginContext.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                DhcpInfo dhcp = wm.getDhcpInfo();
                if (dhcp != null && dhcp.gateway != 0) {
                    int gw = dhcp.gateway;
                    String gwIp = String.format(Locale.US, "%d.%d.%d.%d",
                            (gw & 0xFF), (gw >> 8 & 0xFF), (gw >> 16 & 0xFF), (gw >> 24 & 0xFF));
                    for (int port : new int[] {HostPortParser.DEFAULT_PORT, HostPortParser.LEGACY_PORT}) {
                        try (Socket s = new Socket()) {
                            s.connect(new InetSocketAddress(gwIp, port), 400);
                            return gwIp + ":" + port;
                        } catch (Exception ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}

        return null;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        if (SHOW_DRONES.equals(intent.getAction())) {
            Log.d(TAG, "opening drone panel");
            // კავშირი ფონზე უკვე ცოცხალია — გახსნა მხოლოდ UI-ს აჩვენებს.
            showDropDown(panelView, HALF_WIDTH, FULL_HEIGHT, FULL_WIDTH,
                    HALF_HEIGHT, false, this);
        }
    }

    @Override
    public void onDropDownSelectionRemoved() {
    }

    @Override
    public void onDropDownClose() {
        // განზრახ ცარიელი: ტელემეტრია/follow/trail ფონზე გრძელდება.
    }

    @Override
    public void onDropDownSizeChanged(double width, double height) {
    }

    @Override
    public void onDropDownVisible(boolean v) {
    }

    @Override
    protected void disposeImpl() {
        disposed = true;
        if (bridgeClient != null) {
            bridgeClient.disconnect();
            bridgeClient = null;
        }
        panel.dispose();
    }
}
