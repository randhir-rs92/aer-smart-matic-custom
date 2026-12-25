# Aer Custom — Custom-Interval Android App for Godrej aer Smart Matic

A lightweight (~65 KB), zero-dependency native Android app that unlocks **custom spray intervals (`1–255` minutes)** and **multi-device management** for the **Godrej aer Smart Matic** BLE air freshener — running cleanly alongside the official app.

> **Disclaimer:** Independent community project for personal interoperability. Not affiliated with or endorsed by Godrej Consumer Products Ltd.

---

## Download

- **Direct APK Download (v1.1):** [AerCustom.apk](https://github.com/randhir-rs92/aer-smart-matic-custom/releases/download/v1.1/AerCustom.apk) (~74 KB)
- **All Releases:** [GitHub Releases](https://github.com/randhir-rs92/aer-smart-matic-custom/releases)

*(Enable **Install unknown apps** for your browser or file manager when installing manually. Runs alongside the official Godrej app.)*

---

## Features

### Custom Intervals (Native Hardware Execution)
- Set **any spray interval from 1 to 255 minutes** via the Smart Scheduler (`mT: 103` on `6E400004`).
- The dispenser executes custom schedules natively even when your phone is away or Bluetooth is off.
- Quick chips (`5m`, `10m`, `15m`, `20m`, `30m`, `40m`, `45m`, `60m`, `90m`, `120m`) plus free numeric input.
- Supports **overnight wrap**, **24-hour schedules** (`start == end`), and automatic splitting into multiple blocks (up to 12 blocks / 255 repeats per block).
- Safety confirmation prompt for intervals shorter than 5 minutes.

### Multiple Machines & Easy Identification
- Scan nearby Smart Matic dispensers (with RSSI) or enter a MAC address manually.
- Name each machine (e.g. *Living Room*, *Bathroom*, *Bedroom*) with a custom color tag.
- Quick **Spray** button right on each dashboard card.

### Multiple Schedules per Machine
- Add, edit, toggle ON/OFF, and delete multiple independent schedules per machine.
- Built-in preset templates (*Morning Fresh*, *Work Hours*, *Evening Relax*, *All Day Light*, *Weekend Boost*).
- **Read** schedules directly from the machine (`mT: 109`) with one-tap **Import**.
- **Pause** (`mT: 106, sS: 255`), **Resume** (`mT: 112, rS: 255`), and **Clear All** (`mT: 108`).

### All Official App Controls + Extras
- **Auto-fetch status & clock on connect** (`mT: 107` + `mT: 114`).
- **Customizable background auto-sync** via `JobScheduler` (set interval `1–168` hours + optional preferred start time of day) when your phone is within BLE range.
- **Battery voltage alert** notification (configurable per-machine threshold in mV, default `2600 mV` / `2.60V`, with 24h cooldown) + color-coded voltage readout.
- **Custom Refill Capacity** per machine (default `2200` sprays — easily set `2000`, `2500`, etc.).
- **Hybrid Refill Tracker** (compensates for firmware `3.0.6-T1` not counting custom intervals in `sc[]` by combining exact device counters with computed custom-interval sprays since last **Reset Refill**, plus optional manual offset).
- **Spray Now** (`mT: 104, rI: 0`), official presets (`10m` / `20m` / `40m`), **Stop Spray** (`mT: 106`), **Reset Refill** (`mT: 105`), **Sync Clock** (`mT: 102`).
- **Built-in `?` Guide** covering setup, schedules, hybrid refill tracking, auto-sync, and battery alerts.
- **Yellow → Green connection theme:** Yellow/Amber when disconnected, switches to Green when connected & ready.
- **Live BLE activity log** with decoded CBOR fields and raw TX/RX hex.

---

## Known Hardware Limitations
- **`sprayNow` (`mT: 104`)** only honors `rI = 0, 10, 20, 40`. Custom intervals work through the **Smart Scheduler** (`mT: 103` on `6E400004`).
- **Firmware `3.0.6-T1`** only increments `sc[]` for official `10m / 20m / 40m` schedules (not custom intervals). Use the built-in Hybrid Refill Tracker for accurate refill percentages.
- **Test LED (`mT: 113`)** is intentionally omitted from the app UI because on firmware **`3.0.6-T1`** it latches the LEDs **ON** continuously with no `ledOff` command over BLE (power-cycle to clear).
- **Firmware OTA updates** are intentionally excluded; use the official app for official Godrej firmware updates. Never flash mismatched firmware binaries to a `3.x` unit.
- Close the official Godrej app before connecting so it doesn't hold the BLE connection.

---

## Protocol Reference
See [PROTOCOL.md](PROTOCOL.md) for the complete CBOR GATT specification, message types, packet examples, and `3.0.6-T1` live capture notes.

---

## Build & Install (No Gradle Required)

### Prerequisites
- Windows with PowerShell
- **JDK 8+** (`javac`, `jar`, `keytool`)
- **Android SDK** with `build-tools;34.0.0` and `platforms;android-34`

### Build
```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```
Optional parameters: `-SdkPath`, `-JavaHome`, `-KeystorePath`, `-BuildToolsVersion`, `-PlatformVersion`.

Outputs `AerCustom.apk` in the project root and auto-generates a local `debug.keystore` (gitignored).

### Install via ADB
```powershell
adb install -r .\AerCustom.apk
```

---

## License
[MIT](LICENSE)
