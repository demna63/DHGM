# DHGM — გამოყენების გზამკვლევი

პრაქტიკული ინსტრუქციები: GCS-თან დაკავშირება, bridge, app, plugin, დრონის ცოცხალი ჩვენება.

## 1. კომპონენტები

| კომპონენტი | სად | როლი |
|-----------|-----|------|
| **DHGM app** | Android ტაბლეტი | ტაქტიკური რუკა (ATAK fork, ქართული) |
| **DHGM Drones plugin** | იმავე ტაბლეტზე | ცოცხალი ტელემეტრიის პანელი |
| **dhgm-bridge** | Mac/Linux (ან ტაბლეტი) | MAVLink → CoT + JSON წებო |

app + plugin **ერთი signing key-ითაა** — plugin მხოლოდ DHGM-ზე ჩაიტვირთება.

> **GCS native (რეკომენდებული):** DroneHub-GCS-ს ჩაშენებული DHGM გამოსავალი აქვს
> (Settings → ტელემეტრია → **DHGM / ATAK**) — რეალურ ფრენაზე `dhgm-bridge` **აღარ სჭირდება**
> (იხ. §3). bridge რჩება სიმულაციისა და ტესტისთვის (§4).

## 2. ინსტალაცია (ტაბლეტი)

1. **DHGM app** — `DHGM-*-app.apk` (ძველი ATAK/DHGM ჯერ წაშალე; package `ge.dronehub.dhgm`).
   - გაშვება: EULA → „ვეთანხმები." → „All files access" ჩართე (რუკებისთვის).
2. **Plugin** — `DHGM-Drones-plugin-*.apk` → Plugin Management-ში „დრონები" ჩართე.
   - Compatible უნდა იყოს (მწვანე ✓). Incompatible → plugin-api ვერსია არ ემთხვევა.

## 3. GCS-თან დაკავშირება (native — bridge-გარეშე) ★

რეალური ფრენა DroneHub-GCS-იდან: GCS პირდაპირ აგზავნის CoT-ს (რუკა) და JSON-ს (პანელი).

**პირობა:** Mac (GCS) და ტაბლეტი (DHGM) **ერთ Wi-Fi/subnet-ზე**; router-ზე
**AP/Client Isolation გამორთული** — თორემ multicast ტელეფონამდე ვერ მიაღწევს.

| არხი | დანიშნულება | GCS პარამეტრი |
|------|-------------|---------------|
| CoT multicast `239.2.3.1:6969` (UDP) | დრონი **რუკაზე** | „DHGM-ზე გადაცემა" ჩართული |
| Plugin TCP `8790` | დრონის **პანელი** | „Plugin TCP პორტი" = 8790 |

1. **Mac-ის IP:** `ipconfig getifaddr en0` (Wi-Fi; ცარიელი → `en1`). მაგ.: `192.168.1.243`.
2. **GCS:** Settings → ტელემეტრია → **DHGM / ATAK** → `DHGM-ზე გადაცემა` ჩართე;
   CoT `239.2.3.1:6969`, Plugin TCP `8790`. სიხშირე **2–5 Hz** გლუვი მოძრაობისთვის.
   (MAVLink forwarding `14445` native-რეჟიმში საჭირო აღარაა.)
3. **რუკა (ავტომატური):** DHGM default-ად უსმენს `239.2.3.1:6969`-ს → GCS-ის ჩართვისთანავე
   დრონი გამოჩნდება (`DH-<sysid>`, ლურჯი friendly UAV). დასაყენებელი არაფერია.
4. **პანელი:** toolbar → დრონის ხატულა → host = `<Mac-IP>:8790` → **დაკავშირება**.
5. **Mac firewall:** პირველ დაკავშირებაზე DroneHubGCS-ს → **Allow incoming**
   (System Settings → Network → Firewall → Options).

> **პორტი:** GCS 1.4.1-დან 8790-ია, მანამდე 14550 იყო. DHGM Drones 0.5.1-დან პანელი ორივეს თვითონ ცდის.
> 0.5.0-ში და უფრო ძველში პორტი ხელით ჩაწერე, `<Mac-IP>:8790` („ავტო“ ძველ პორტს ირჩევს).

**Troubleshooting:**
- რუკაზე დრონი არ ჩანს → multicast იბლოკება: AP isolation, VPN, ან სხვადასხვა subnet.
- პანელი ვერ უერთდება → Mac IP / firewall / პორტი; ტაბლეტიდან `ping <Mac-IP>` შეამოწმე.
- მოძრაობა „ხტუნავს" → GCS სიხშირე 1 Hz-ია; ↑ 2–5 Hz.

## 4. bridge — სიმულაცია / ტესტი (Mac)

bridge რეალურ ფრენას აღარ სჭირდება (§3). გამოიყენე **სიმულირებული დრონისთვის**, ან თუ
GCS native-გამოსავალი მიუწვდომელია.

```bash
cd DHGM/bridge

# რუკაზე დრონი (CoT multicast) — ერთ Wi-Fi-ზე
python3 dhgm_bridge.py --sim

# პანელისთვის JSON (⚠️ 0.0.0.0 — ტელეფონი localhost-ს ვერ წვდება)
python3 dhgm_bridge.py --sim --plugin-tcp 0.0.0.0:8790

# რამდენიმე დრონი (პანელის ტესტი)
python3 dhgm_bridge.py --sim --sim-drones 3 --plugin-tcp 0.0.0.0:8790

# რეალური GCS ტელემეტრია (Settings → MAVLink → forwarding, udp:14445)
python3 dhgm_bridge.py --plugin-tcp 0.0.0.0:8790

# GCS სხვა კომპიუტერზეა (MAVLink default მხოლოდ 127.0.0.1-ზე ისმინება)
python3 dhgm_bridge.py --mavlink 0.0.0.0:14445 --plugin-tcp 0.0.0.0:8790

# ტესტისთვის — CoT stdout-ზე, ქსელის გარეშე
python3 dhgm_bridge.py --sim --dry-run --max-ticks 3
```

პორტი დაკავებულია (`Address already in use`)? → `pkill -f dhgm_bridge.py`.

## 5. პანელში დრონის ნახვა

1. წყარო გაუშვი: **GCS native** (§3) ან **bridge** `--plugin-tcp 0.0.0.0:8790`-ით (§4).
2. ტაბლეტზე: toolbar → დრონის ხატულა → პანელი.
3. **ავტო-აღმოჩენა:** დააჭირე **„ავტო"** ღილაკს — პლაგინი CoT multicast-ით 1-2 წამში თავად იპოვის Mac/GCS IP-ს და დაუკავშირდება! (ან შეიყვანე ხელით: `192.168.1.243:8790` → **დაკავშირება**).
4. **დრონის ბარათი:**
   - **tap** → რუკა ცენტრდება; **მეორე tap** → follow (`▶`, რუკა მიჰყვება). რუკის ხელით გაწევისას follow 4 წამით ჩერდება, რომ კამერამ ხელი არ შეგიშალოთ.
   - **მანძილი და აზიმუტი:** ბარათზე ჩანს დაშორება და კურსი ტაბლეტიდან დრონამდე (მაგ. `1.4 km · 065°`).
   - **📍 ნიშნული:** ერთი დაჭერით სვამს ATAK მარკერს დრონის მიმდინარე კოორდინატებზე.
   - **📋 კოორდინატები:** აკოპირებს დრონის კოორდინატებს (`lat, lon`).
   - **საგანგაშო შეტყობინებები:** ბატარეა < 20%, RC < 30% ან RTL/FAILSAFE რეჟიმისას პანელი გამოსცემს ხმოვან/ვიბრაციულ სიგნალს და ბარათზე აჩვენებს წითელ ბანერს.
   - **კავშირის გაწყვეტა (Lost Link):** დრონის გაქრობის ნაცვლად ბარათი ინარჩუნებს ბოლო ცნობილ კოორდინატებს, სიმაღლეს, გასულ დროს და რუკის trail-ს დრონის მოსაძებნად.

## 6. ცნობილი დეტალები

- **Map lag pan/zoom-ზე** — ATAK breadcrumb trail მოძრავ დრონზე. გამორთვა:
  Settings → Display Preferences → Bread Crumb Preferences.
- **სიჩქარე MPH-ში** — Settings → Units → m/s ან km/h.
- **„NO GPS" წითელი** — ტაბლეტის location გამორთულია ან ნებართვა არ მიეცა. DHGM მდებარეობას
  პირველ გაშვებაზე ერთხელ ითხოვს; უარის შემდეგ: Settings → Apps → DHGM → Location. მის გარეშე
  დრონის ბარათზე მანძილი/აზიმუტი არ ჩანს (რუკაზე დრონი მაინც ჩანს).

## 7. Build (დეველოპერებისთვის)

APK იწყობა GitHub Actions-ზე (`.github/workflows/build-dhgm.yml`) — იხ. [CLAUDE.md](../CLAUDE.md).
ლოკალურად ხელახლა მოაწერე install-მდე:
```bash
apksigner sign --ks custom/keys/dhgm.keystore --ks-key-alias dhgm-release \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out signed.apk downloaded.apk
```
