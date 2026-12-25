# DHGM Drones — ATAK plugin

ATAK-CIV plugin SDK-ზე დაფუძნებული მოდული — დრონების პანელი + bridge TCP JSON.

## სტატუსი

მუშაობს და ყოველ release-ს ახლავს (`DHGM-Drones-<ver>.apk`). APK-ს GitHub Actions აწყობს
(`.github/workflows/build-dhgm.yml`), რადგან ATAK-CIV-ის წყარო და plugin SDK სჭირდება.
სპეციფიკაცია: `docs/phase2-drone-panel.md`. SDK-ის გარეშე ტესტები: `bash tools/run-plugin-jvm-tests.sh`.

## ლოკალური განვითარება

```bash
# bridge JSON stream
cd bridge && python3 dhgm_bridge.py --sim --plugin-tcp 0.0.0.0:8790

# plugin: პანელზე host = Mac-ის LAN IP:8790 (bridge stderr-ზე ბეჭდავს)
# USB-ით LAN-ის გარეშე: adb reverse tcp:8790 tcp:8790 → host = 127.0.0.1:8790
```

## სტრუქტურა

```
plugin/dhgm-drones/
├── README.md
└── app/src/main/
    ├── assets/plugin.xml
    ├── java/ge/dronehub/dhgm/plugin/
    │   ├── DhgmDronesLifecycle.java
    │   ├── DhgmDronesTool.java
    │   ├── DhgmDronesDropDownReceiver.java
    │   ├── DhgmDronesMapComponent.java
    │   └── BridgeTcpClient.java
    └── res/
        ├── layout/drone_panel.xml
        ├── layout/drone_card.xml
        ├── values/strings.xml
        └── values-ka/strings.xml
```
