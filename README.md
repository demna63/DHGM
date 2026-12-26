<p align="center"><img src="docs/images/social-preview.png" alt="Illustration: two drones with their tracks on the DHGM map" width="860"></p>

<p align="center">
  <a href="https://github.com/demna63/DHGM/releases/latest"><img src="https://img.shields.io/github/v/release/demna63/DHGM?label=download&color=0F7F79" alt="Latest release"></a>
  <a href="https://github.com/demna63/DHGM/actions/workflows/build-dhgm.yml"><img src="https://github.com/demna63/DHGM/actions/workflows/build-dhgm.yml/badge.svg?branch=main" alt="Build"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPLv3-blue.svg" alt="License: GPLv3"></a>
</p>

<p align="center"><b>English</b> · <a href="README.ka.md">ქართული</a></p>

# DHGM: DroneHub Georgia Map

A map app for Android phones and tablets that shows your drones live, for a team on the same network. It is based on
[ATAK-CIV](https://github.com/deptofdefense/AndroidTacticalAssaultKit-CIV) 4.6, speaks Georgian and English, and gets the
drones from [DroneHub GCS](https://github.com/demna63/DroneHub-GCS), our ground control station for PX4 and ArduPilot.

**[Download](https://github.com/demna63/DHGM/releases/latest)** · [Website](https://demna63.github.io/DHGM/) · [Report a problem](https://github.com/demna63/DHGM/issues)

## What it does

- **Drones on the map:** position, heading, altitude and speed of every vehicle that the ground station sees.
- **A panel for each drone:** battery, flight mode, GPS, radio link, distance and direction from you.
- **Follow and trail:** tap a drone to center it, tap again to follow it. Its track stays on the map.
- **Warnings:** low battery, weak radio link, return or failsafe mode, by sound and vibration.
- **Lost link:** the last position, altitude and time stay, to help find the aircraft.
- **From ATAK:** offline maps, markers, routes, measuring and chat between devices on the same network.

DHGM only shows drones. It cannot control them.

## How it works

```mermaid
flowchart LR
  D[Drone<br>PX4 or ArduPilot] -->|MAVLink| G[DroneHub GCS<br>computer]
  G -->|map: CoT, UDP 239.2.3.1:6969| A[DHGM<br>Android]
  G -->|panel: JSON, TCP 8790| A
```

The computer and the Android device must be on the same Wi-Fi network, without client isolation in the router.

## Install

1. From the [latest release](https://github.com/demna63/DHGM/releases/latest), install `DHGM-…-app.apk`, then `DHGM-Drones-…apk`.
   Play Protect warns because the files come from outside the Play Store: **More details → Install anyway**.
   [How to check that they are ours](docs/distribution.md#play-protect).
2. In DHGM, open Plugin Management and turn the drone panel on.
3. In DroneHub GCS: **Application Settings → Telemetry → DHGM → Forward to DHGM**.
4. The drone appears on the map. For the panel, tap the drone icon in the toolbar, then **Auto**, or type the address of the
   computer, for example `192.168.1.20:8790`.

The app starts in Georgian. To change it: **ენა / Language** in the toolbar.

> **DHGM Drones 0.5.0 and older** use port 14550 by themselves. With DroneHub GCS 1.4.1 or later, type the address with `:8790`.

### Try it without a drone

```bash
git clone https://github.com/demna63/DHGM.git && cd DHGM
pip install -r bridge/requirements.txt
python3 bridge/dhgm_bridge.py --sim --sim-drones 3 --plugin-tcp 0.0.0.0:8790
```

The same script also forwards MAVLink from other ground stations (`udp:14445`, on this computer by default; add
`--mavlink 0.0.0.0:14445` to accept it from another computer). Run either the script or the forwarding in
DroneHub GCS, not both.

## For developers

The ATAK sources stay outside this repository. We keep an overlay (`custom/`), the drone panel as an ATAK plugin (`plugin/`) and
the bridge (`bridge/`). GitHub Actions builds the APKs, because the native part of ATAK builds only on Linux.

```bash
cd bridge && python3 -m unittest discover -s tests && cd ..   # bridge
bash tools/run-plugin-jvm-tests.sh                            # connection code of the plugin
python3 tools/check-overlay-invariants.py --source-only       # overlay and translations
```

Bug reports, tests on different devices and translation fixes are welcome, in English or Georgian. More detailed documents are in Georgian:
[usage](docs/usage.md), [structure](docs/development.md), [plugin protocol](docs/phase2-drone-panel.md),
[updating ATAK](docs/atak-upgrade.md), [releases and signing](docs/distribution.md).

## License

[GPLv3](LICENSE), like ATAK-CIV. See [NOTICE](NOTICE) and [how to get the source](SOURCE_CODE.md). This is an independent project,
not affiliated with or endorsed by the TAK Product Center or the U.S. Government. ATAK and TAK are their trademarks.
