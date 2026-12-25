# Godrej aer Smart Matic — BLE Protocol Notes

All commands and responses were verified against the Android companion protocol and live testing on firmware **`3.0.6-T1`** (`sV=101110`).

## GATT Profile

| Role | UUID | Properties / Notes |
|---|---|---|
| **Service** | `6E400000-B5A3-F393-E0A9-E50E24DCCA9E` | Primary service |
| **Response** | `6E400001-B5A3-F393-E0A9-E50E24DCCA9E` | `notify`, `read` — **no `0x2902` CCCD descriptor**! On Android, call `setCharacteristicNotification(ch, true)` without writing CCCD. |
| **Provision** | `6E400002-B5A3-F393-E0A9-E50E24DCCA9E` | `write-without-response`, `notify`, `read` |
| **Action** | `6E400003-B5A3-F393-E0A9-E50E24DCCA9E` | `write-without-response`, `notify`, `read` |
| **Schedule** | `6E400004-B5A3-F393-E0A9-E50E24DCCA9E` | `write-without-response`, `notify`, `read` |
| **OTA (Telink)** | `00010203-0405-0607-0809-0a0b0c0d1912` / `...2b12` | Firmware updates (handled by official app only) |

- Write type: **`WRITE_TYPE_NO_RESPONSE`**
- Recommended MTU: **`185`**
- Encoding: **Unencrypted indefinite-length CBOR** (`0xBF ... 0xFF`)
- Every request includes `mT` (message type) and `mN` (message number echoed in the response).
- Success responses include `ack: 200` (`0xC8`).

## Command Table

| Action | Req `mT` | Char | Request CBOR Fields | Resp `mT` | Response Fields / Notes |
|---|---|---|---|---|---|
| Provision | `101` | `0002` | `mN`, `dN` (string), `pK` (int) | `151` | `ack` |
| Set Time | `102` | `0003` | `mN`, `eP` (uint64 `0x1B` UTC epoch), `tZ` (offset min × `-1`; IST = `-330`), `tD` (DST ms) | `152` | `ack` |
| Set Schedules | `103` | `0004` | `mN`, `S`: array (max 12) of `{"s": bytes[5]}` | `153` | `ack` — **custom intervals (1–255 min) execute natively!** |
| Spray Now / Auto Mode | `104` | `0003` | `mN`, `rI` (`0` = instant spray; `10`/`20`/`40` = auto preset) | `154` | `ack` — firmware ignores custom `rI` values (e.g. `rI=1`) |
| Reset Refill | `105` | `0003` | `mN`, `rR`: `true` | `155` | `ack` — resets onboard spray counters to `0` |
| Stop Spray / Pause Schedule | `106` | `0003` | `mN`, `sS`: `true` (stop spray) or `0..9` (slot) or `128` (current) or `255` (all) | `156` | `ack` |
| Fetch Status | `107` | `0003` | `mN` | `157` | `ack`, `bV`, `fV`, `cS`, `sV`, `sC` (see below) |
| Remove All Schedules | `108` | `0003` | `mN` | `158` | `ack` |
| Retrieve Schedules | `109` | `0003` | `mN` | `159` | `ack`, `S`: array of `{"s": bytes[5]}` |
| Set Unique ID | `110` | `0003` | `mN`, `uID` (uint64 `0x1B`) | `160` | `ack` |
| Get Unique ID | `111` | `0003` | `mN` | `161` | `ack`, `uID` |
| Restart Schedule | `112` | `0003` | `mN`, `rS`: `0..9` / `128` / `255` (all) | `162` | `ack` |
| Test LED | `113` | `0003` | `mN` | `163` | `ack` — factory command unused by official app UI; on **`3.0.6-T1`**, LEDs latch **ON** continuously (no `ledOff` command; power-cycle to clear) |
| Get Time | `114` | `0003` | `mN` | `164` | `ack`, `tID` (local wall-clock time as UTC-shifted epoch) |

## Schedule Entry (`s`: 5 bytes)

```text
[ weekMask, startHour, startMin, repeatCount, intervalMin ]
```

- `weekMask`: bitmask — `Mon=64, Tue=32, Wed=16, Thu=8, Fri=4, Sat=2, Sun=1` (every day = `0x7F`, weekdays = `0x7C`, weekends = `0x03`)
- `startHour`: `0..23`
- `startMin`: `0..59`
- `repeatCount`: `1..255` (`(endMin - startMin) / intervalMin`). Longer windows can be split across multiple blocks (up to 12 blocks total in `S`).
- `intervalMin`: `1..255` minutes (e.g. `1`, `5`, `15`, `25`, `30`, `60`, `90`, `120`).

### Example Packets (Hex)

- Instant single spray (`mT=104, mN=154, rI=0`):
  `BF626D541868626D4E189A62724900FF`
- Stop spray (`mT=106, mN=156, sS=true`):
  `BF626D54186A626D4E189C627353F5FF`
- Remove all schedules (`mT=108, mN=158`):
  `BF626D54186C626D4E189EFF`
- Fetch status (`mT=107, mN=157`):
  `BF626D54186B626D4E189DFF`
- Retrieve schedules (`mT=109, mN=159`):
  `BF626D54186D626D4E189FFF`
- Test LED (`mT=113, mN=163`):
  `BF626D541871626D4E18A3FF`
- Every day, 09:00–21:00, every 15 min (`48` repeats):
  `BF626D541867626D4E18A061539FBF6173457F0900300FFFFFFF`

## Status Response (`mT: 157`) Example (Firmware `3.0.6-T1`)

```json
{
  "mT": 157,
  "mN": 157,
  "ack": 200,
  "bV": 2797,
  "fV": "3.0.6-T1",
  "cS": 0,
  "sV": "101110",
  "sC": {
    "sn": [2, 0, 0, 0],
    "sc": [0, 0, 17],
    "bn": [0, 0, 0]
  }
}
```

- `bV`: battery voltage in millivolts (2×AA fresh ≈ 3000–3200 mV)
- `cS`: current status (`0` / `111` = off/custom; `112/121/131` = 10m; `113/122/132` = 20m; `114/123/133` = 40m)
- `sn`: manual spray counts `[rI=0, 10m, 20m, 40m]`
- `sc`: scheduled spray counts `[10m, 20m, 40m]` — **Note:** on firmware `3.0.6-T1`, custom-interval scheduled sprays (≠ 10/20/40) do **not** increment `sc[]`, whereas `sn[0]` does increment on every `Spray Now`.
- `bn`: physical button press counts `[10m, 20m, 40m]`

## Get Time Response (`mT: 164`)

- `tID` is stored as the device's **local wall-clock time represented as a UTC epoch**. Format it with `TimeZone = UTC` to avoid double-applying the phone's timezone offset.
