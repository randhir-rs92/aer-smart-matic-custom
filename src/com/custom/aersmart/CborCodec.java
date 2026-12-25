package com.custom.aersmart;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * CBOR encoder & decoder matching Godrej aer Smart Matic
 * (com.cwdin.cwdtranscoderlibrary.Transcoder & CwdDecodingClient).
 */
public final class CborCodec {
    public static final String SERVICE_UUID = "6E400000-B5A3-F393-E0A9-E50E24DCCA9E";
    public static final String RESPONSE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E";
    public static final String ACTION_UUID = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E";
    public static final String SCHED_UUID = "6E400004-B5A3-F393-E0A9-E50E24DCCA9E";

    public static final int MAX_BLOCKS = 12;
    public static final int TOTAL_REFILL_SPRAYS = 2200;

    public static final class ScheduleBlock {
        public final int weekMask;
        public final int startHour;
        public final int startMin;
        public final int repeatCount;
        public final int intervalMin;

        public ScheduleBlock(int weekMask, int startHour, int startMin, int repeatCount, int intervalMin) {
            this.weekMask = weekMask & 0x7F;
            this.startHour = startHour;
            this.startMin = startMin;
            this.repeatCount = repeatCount;
            this.intervalMin = intervalMin;
        }

        public byte[] toBytes() {
            return new byte[]{
                (byte) weekMask,
                (byte) startHour,
                (byte) startMin,
                (byte) repeatCount,
                (byte) intervalMin
            };
        }
    }

    public static final class DecodedResponse {
        public int mT;
        public int mN;
        public int ack;
        public int batteryRaw = -1;
        public String firmware = "";
        public int currentStatus = 0;
        public int sprayNow0, sprayNow10, sprayNow20, sprayNow40;
        public int sched10, sched20, sched40;
        public int btn10, btn20, btn40;
        public long deviceEpoch = 0;
        public List<ScheduleBlock> schedules = new ArrayList<>();
        public String rawHex = "";
        public String debugMap = "";

        public int totalSprays() {
            return sprayNow0 + sprayNow10 + sprayNow20 + sprayNow40
                + sched10 + sched20 + sched40
                + btn10 + btn20 + btn40;
        }

        public int refillPercentage() {
            return refillPercentage(TOTAL_REFILL_SPRAYS);
        }

        public int refillPercentage(int capacity) {
            int cap = Math.max(1, capacity);
            int sc = Math.min(cap, totalSprays());
            return Math.round(((cap - sc) / (float) cap) * 100f);
        }

        public int currentInterval() {
            if (currentStatus == 112 || currentStatus == 121 || currentStatus == 131) return 10;
            if (currentStatus == 113 || currentStatus == 122 || currentStatus == 132) return 20;
            if (currentStatus == 114 || currentStatus == 123 || currentStatus == 133) return 40;
            return 0;
        }
    }

    private CborCodec() {}

    private static void writeUint(ByteArrayOutputStream out, long val, int major) {
        int prefix = major << 5;
        if (val < 24) {
            out.write(prefix | (int) val);
        } else if (val < 256) {
            out.write(prefix | 24);
            out.write((int) val);
        } else if (val < 65536) {
            out.write(prefix | 25);
            out.write((int) ((val >> 8) & 0xFF));
            out.write((int) (val & 0xFF));
        } else if (val < (1L << 32)) {
            out.write(prefix | 26);
            for (int i = 3; i >= 0; i--) out.write((int) ((val >> (i * 8)) & 0xFF));
        } else {
            out.write(prefix | 27);
            for (int i = 7; i >= 0; i--) out.write((int) ((val >> (i * 8)) & 0xFF));
        }
    }

    private static void writeInt(ByteArrayOutputStream out, long val) {
        if (val >= 0) writeUint(out, val, 0);
        else writeUint(out, -1L - val, 1);
    }

    private static void writeString(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeUint(out, b.length, 3);
        out.write(b, 0, b.length);
    }

    private static void writeBytes(ByteArrayOutputStream out, byte[] b) {
        writeUint(out, b.length, 2);
        out.write(b, 0, b.length);
    }

    public static byte[] encodeSetTime(int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long epochSec = System.currentTimeMillis() / 1000L;
        int tzOffsetMin = (TimeZone.getDefault().getRawOffset() / 60000) * -1;
        int dst = TimeZone.getDefault().getDSTSavings();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 102, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "eP");
        out.write(0x1B);
        for (int i = 7; i >= 0; i--) out.write((int) ((epochSec >> (i * 8)) & 0xFF));
        writeString(out, "tZ"); writeInt(out, tzOffsetMin);
        writeString(out, "tD"); writeInt(out, dst);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeGetTime(int msgNum) {
        return simpleMsg(114, msgNum);
    }

    public static byte[] encodeSprayNow(int msgNum, int repeatInterval) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 104, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "rI"); writeUint(out, repeatInterval, 0);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeRefillReset(int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 105, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "rR"); out.write(0xF5);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeStopSpray(int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 106, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "sS"); out.write(0xF5);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeStopAllSchedules(int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 106, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "sS"); writeUint(out, 255, 0);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeRestartAllSchedules(int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 112, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "rS"); writeUint(out, 255, 0);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeRemoveSchedule(int msgNum) {
        return simpleMsg(108, msgNum);
    }

    public static byte[] encodeRetrieveSchedule(int msgNum) {
        return simpleMsg(109, msgNum);
    }

    public static byte[] encodeFetchStatus(int msgNum) {
        return simpleMsg(107, msgNum);
    }

    public static byte[] encodeTestLed(int msgNum) {
        return simpleMsg(113, msgNum);
    }

    private static byte[] simpleMsg(int mT, int msgNum) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, mT, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static byte[] encodeSchedules(int msgNum, List<ScheduleBlock> blocks) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xBF);
        writeString(out, "mT"); writeUint(out, 103, 0);
        writeString(out, "mN"); writeUint(out, msgNum, 0);
        writeString(out, "S");
        out.write(0x9F);
        for (ScheduleBlock b : blocks) {
            out.write(0xBF);
            writeString(out, "s");
            writeBytes(out, b.toBytes());
            out.write(0xFF);
        }
        out.write(0xFF);
        out.write(0xFF);
        return out.toByteArray();
    }

    public static String toHex(byte[] data) {
        char[] hex = "0123456789ABCDEF".toCharArray();
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }

    private static final class Reader {
        final byte[] d;
        int p = 0;
        Reader(byte[] d) { this.d = d; }
        Object read() {
            if (p >= d.length) return null;
            int b = d[p++] & 0xFF;
            int major = b >>> 5;
            int addl = b & 0x1F;
            if (major == 7 && addl == 31) return BREAK;
            long val;
            if (addl < 24) val = addl;
            else if (addl == 24) val = d[p++] & 0xFF;
            else if (addl == 25) { val = ((d[p] & 0xFFL) << 8) | (d[p + 1] & 0xFFL); p += 2; }
            else if (addl == 26) {
                val = 0;
                for (int i = 0; i < 4; i++) val = (val << 8) | (d[p++] & 0xFFL);
            } else if (addl == 27) {
                val = 0;
                for (int i = 0; i < 8; i++) val = (val << 8) | (d[p++] & 0xFFL);
            } else if (addl == 31) {
                val = -1;
            } else {
                val = addl;
            }
            if (major == 0) return val;
            if (major == 1) return -1L - val;
            if (major == 2) {
                int len = (int) val;
                byte[] out = new byte[Math.max(0, Math.min(len, d.length - p))];
                System.arraycopy(d, p, out, 0, out.length);
                p += out.length;
                return out;
            }
            if (major == 3) {
                int len = (int) val;
                int safe = Math.max(0, Math.min(len, d.length - p));
                String s = new String(d, p, safe, StandardCharsets.UTF_8);
                p += safe;
                return s;
            }
            if (major == 4) {
                List<Object> list = new ArrayList<>();
                if (val == -1) {
                    while (p < d.length) {
                        Object it = read();
                        if (it == BREAK) break;
                        list.add(it);
                    }
                } else {
                    for (int i = 0; i < val && p < d.length; i++) list.add(read());
                }
                return list;
            }
            if (major == 5) {
                Map<String, Object> map = new HashMap<>();
                if (val == -1) {
                    while (p < d.length) {
                        Object k = read();
                        if (k == BREAK) break;
                        Object v = read();
                        if (k != null) map.put(String.valueOf(k), v);
                    }
                } else {
                    for (int i = 0; i < val && p < d.length; i++) {
                        Object k = read();
                        Object v = read();
                        if (k != null) map.put(String.valueOf(k), v);
                    }
                }
                return map;
            }
            if (major == 7) {
                if (addl == 20) return Boolean.FALSE;
                if (addl == 21) return Boolean.TRUE;
                return null;
            }
            return null;
        }
        static final Object BREAK = new Object();
    }

    private static int asInt(Object o, int def) {
        if (o instanceof Long) return ((Long) o).intValue();
        if (o instanceof Integer) return (Integer) o;
        return def;
    }

    private static long asLong(Object o, long def) {
        if (o instanceof Long) return (Long) o;
        if (o instanceof Integer) return ((Integer) o).longValue();
        return def;
    }

    @SuppressWarnings("unchecked")
    public static DecodedResponse decode(byte[] data) {
        DecodedResponse r = new DecodedResponse();
        r.rawHex = toHex(data);
        try {
            Object root = new Reader(data).read();
            if (root instanceof Map) {
                Map<String, Object> m = (Map<String, Object>) root;
                r.debugMap = String.valueOf(m);
                r.mT = asInt(m.get("mT"), 0);
                r.mN = asInt(m.get("mN"), 0);
                r.ack = asInt(m.get("ack"), 0);
                if (r.mT == 157) {
                    // Try structured CBOR fields first, then fall back to CwdDecodingClient hex offsets
                    if (m.containsKey("bV") || m.containsKey("fV") || m.containsKey("cS")) {
                        r.batteryRaw = asInt(m.get("bV"), -1);
                        Object fv = m.get("fV");
                        if (fv != null) r.firmware = String.valueOf(fv);
                        r.currentStatus = asInt(m.get("cS"), 0);
                    }
                    // Parse structured CBOR spray counters directly (works across all firmware versions)
                    Object scObj = m.get("sC");
                    boolean parsedSc = false;
                    if (scObj instanceof Map) {
                        Map<String, Object> scMap = (Map<String, Object>) scObj;
                        Object sn = scMap.get("sn");
                        if (sn instanceof List) {
                            List<Object> snList = (List<Object>) sn;
                            if (snList.size() >= 4) {
                                r.sprayNow0 = asInt(snList.get(0), 0);
                                r.sprayNow10 = asInt(snList.get(1), 0);
                                r.sprayNow20 = asInt(snList.get(2), 0);
                                r.sprayNow40 = asInt(snList.get(3), 0);
                                parsedSc = true;
                            }
                        }
                        Object sc = scMap.get("sc");
                        if (sc instanceof List) {
                            List<Object> scList = (List<Object>) sc;
                            if (scList.size() >= 3) {
                                r.sched10 = asInt(scList.get(0), 0);
                                r.sched20 = asInt(scList.get(1), 0);
                                r.sched40 = asInt(scList.get(2), 0);
                                parsedSc = true;
                            }
                        }
                        Object bn = scMap.get("bn");
                        if (bn instanceof List) {
                            List<Object> bnList = (List<Object>) bn;
                            if (bnList.size() >= 3) {
                                r.btn10 = asInt(bnList.get(0), 0);
                                r.btn20 = asInt(bnList.get(1), 0);
                                r.btn40 = asInt(bnList.get(2), 0);
                                parsedSc = true;
                            }
                        }
                    }
                    // Fallback to legacy CwdDecodingClient hex offsets if sC map wasn't present
                    if (!parsedSc) {
                        parseStatusCountersFromHex(r, data, r.rawHex);
                    }
                } else if (r.mT == 159) {
                    Object sObj = m.get("S");
                    if (sObj instanceof List) {
                        for (Object el : (List<Object>) sObj) {
                            if (el instanceof Map) {
                                Object sb = ((Map<String, Object>) el).get("s");
                                if (sb instanceof byte[]) {
                                    byte[] arr = (byte[]) sb;
                                    if (arr.length >= 5) {
                                        r.schedules.add(new ScheduleBlock(
                                            arr[0] & 0xFF, arr[1] & 0xFF, arr[2] & 0xFF, arr[3] & 0xFF, arr[4] & 0xFF
                                        ));
                                    }
                                }
                            }
                        }
                    }
                } else if (r.mT == 164) {
                    if (m.containsKey("tID")) r.deviceEpoch = asLong(m.get("tID"), 0);
                    else if (m.containsKey("eP")) r.deviceEpoch = asLong(m.get("eP"), 0);
                    else if (m.containsKey("tM")) r.deviceEpoch = asLong(m.get("tM"), 0);
                    else if (r.rawHex.length() >= 60) {
                        r.deviceEpoch = Long.parseLong(r.rawHex.substring(44, 60), 16);
                    }
                }
            }
        } catch (Exception ignored) {
            // Fallback partial parse
            if (r.rawHex.length() >= 34) {
                try {
                    r.mT = Integer.parseInt(r.rawHex.substring(10, 12), 16);
                    r.mN = Integer.parseInt(r.rawHex.substring(20, 22), 16);
                    r.ack = Integer.parseInt(r.rawHex.substring(32, 34), 16);
                    if (r.mT == 157) parseStatusCountersFromHex(r, data, r.rawHex);
                } catch (Exception ignored2) {}
            }
        }
        return r;
    }

    private static void parseStatusCountersFromHex(DecodedResponse r, byte[] raw, String hex) {
        try {
            if (r.batteryRaw < 0 && hex.length() >= 50) {
                r.batteryRaw = (int) Long.parseLong(hex.substring(42, 50), 16);
            }
            if (raw.length > 20 && raw.length < 83 && hex.length() >= 162) {
                if (r.firmware.isEmpty()) {
                    String fwNum = String.valueOf(Integer.parseInt(hex.substring(58, 60), 16));
                    if (fwNum.length() >= 2) r.firmware = fwNum.charAt(0) + "." + fwNum.substring(1);
                }
                if (r.currentStatus == 0) r.currentStatus = Integer.parseInt(hex.substring(68, 70), 16);
                r.sprayNow0 = Integer.parseInt(hex.substring(88, 92), 16);
                r.sprayNow10 = Integer.parseInt(hex.substring(94, 98), 16);
                r.sprayNow20 = Integer.parseInt(hex.substring(100, 104), 16);
                r.sprayNow40 = Integer.parseInt(hex.substring(106, 110), 16);
                r.sched10 = Integer.parseInt(hex.substring(120, 124), 16);
                r.sched20 = Integer.parseInt(hex.substring(126, 130), 16);
                r.sched40 = Integer.parseInt(hex.substring(132, 136), 16);
                r.btn10 = Integer.parseInt(hex.substring(146, 150), 16);
                r.btn20 = Integer.parseInt(hex.substring(152, 156), 16);
                r.btn40 = Integer.parseInt(hex.substring(158, 162), 16);
            } else if (raw.length >= 83 && hex.length() >= 176) {
                if (r.firmware.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    String fwh = hex.substring(58, 74);
                    for (int i = 0; i < 16; i += 2) {
                        char ch = (char) Integer.parseInt(fwh.substring(i, i + 2), 16);
                        if (ch >= 32 && ch < 127) sb.append(ch);
                    }
                    r.firmware = sb.toString().trim();
                }
                if (r.currentStatus == 0) r.currentStatus = Integer.parseInt(hex.substring(82, 84), 16);
                r.sprayNow0 = Integer.parseInt(hex.substring(102, 106), 16);
                r.sprayNow10 = Integer.parseInt(hex.substring(108, 112), 16);
                r.sprayNow20 = Integer.parseInt(hex.substring(114, 118), 16);
                r.sprayNow40 = Integer.parseInt(hex.substring(120, 124), 16);
                r.sched10 = Integer.parseInt(hex.substring(134, 138), 16);
                r.sched20 = Integer.parseInt(hex.substring(140, 144), 16);
                r.sched40 = Integer.parseInt(hex.substring(146, 150), 16);
                r.btn10 = Integer.parseInt(hex.substring(160, 164), 16);
                r.btn20 = Integer.parseInt(hex.substring(166, 170), 16);
                r.btn40 = Integer.parseInt(hex.substring(172, 176), 16);
            }
        } catch (Exception ignored) {}
    }
}
