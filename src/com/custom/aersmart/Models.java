package com.custom.aersmart;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class Models {
    public static final int[] DAY_BITS = {64, 32, 16, 8, 4, 2, 1}; // Mon..Sun
    public static final String[] DAY_SHORT = {"M", "T", "W", "T", "F", "S", "S"};
    public static final String[] DAY_NAMES = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    public static final String[] COLOR_NAMES = {"Teal", "Blue", "Violet", "Amber", "Coral", "Slate"};
    public static final int[] COLOR_VALUES = {
        0xFF00C9A7, 0xFF38BDF8, 0xFFA78BFA, 0xFFFBBF24, 0xFFFB7185, 0xFF94A3B8
    };

    public static final class DeviceItem {
        public String id;
        public String name;
        public String mac;
        public int colorIndex;
        // Cached status telemetry
        public int refillPct = -1;
        public int totalSprays = 0;
        public int totalRefillSprays = 2200;
        public long refillStartMs = 0L;
        public int manualEstOffset = 0;
        public int batteryRaw = -1;
        public int lowBattMv = 2600;
        public long lastSyncMs = 0L;
        public long lastBattAlertMs = 0L;
        public String firmware = "";
        public int currentStatus = 0;
        public int currentInterval = 0;
        public int sprayNow0, sprayNow10, sprayNow20, sprayNow40;
        public int sched10, sched20, sched40;
        public int btn10, btn20, btn40;
        public List<ScheduleItem> schedules = new ArrayList<>();

        public DeviceItem(String id, String name, String mac, int colorIndex) {
            this.id = id;
            this.name = name;
            this.mac = mac.toUpperCase();
            this.colorIndex = Math.max(0, Math.min(colorIndex, COLOR_VALUES.length - 1));
        }

        public int activeScheduleCount() {
            int c = 0;
            for (ScheduleItem s : schedules) if (s.enabled) c++;
            return c;
        }

        public int computeRefillPct(int sprayCount) {
            int cap = Math.max(1, totalRefillSprays);
            int sc = Math.min(cap, Math.max(0, sprayCount));
            return Math.round(((cap - sc) / (float) cap) * 100f);
        }

        /**
         * Firmware 3.0.6-T1 only increments sc[] for official 10/20/40m intervals.
         * Estimate additional scheduled sprays from custom intervals since refillStartMs.
         */
        public int computeEstCustomSchedSprays(long nowMs) {
            if (refillStartMs <= 0L || nowMs <= refillStartMs) return 0;
            long maxLookback = 365L * 86400_000L;
            long since = Math.max(refillStartMs, nowMs - maxLookback);
            java.util.List<CborCodec.ScheduleBlock> customBlocks = new java.util.ArrayList<>();
            int rem = CborCodec.MAX_BLOCKS;
            for (ScheduleItem s : schedules) {
                if (!s.enabled) continue;
                if (s.intervalMin == 10 || s.intervalMin == 20 || s.intervalMin == 40) continue;
                if (rem <= 0) break;
                java.util.List<CborCodec.ScheduleBlock> blks = s.toBlocks(rem);
                customBlocks.addAll(blks);
                rem -= blks.size();
            }
            if (customBlocks.isEmpty()) return 0;

            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(since);
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
            cal.set(java.util.Calendar.MINUTE, 0);
            cal.set(java.util.Calendar.SECOND, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);

            int count = 0;
            while (cal.getTimeInMillis() <= nowMs) {
                int dow = cal.get(java.util.Calendar.DAY_OF_WEEK);
                int dayBit;
                switch (dow) {
                    case java.util.Calendar.MONDAY:    dayBit = 64; break;
                    case java.util.Calendar.TUESDAY:   dayBit = 32; break;
                    case java.util.Calendar.WEDNESDAY: dayBit = 16; break;
                    case java.util.Calendar.THURSDAY:  dayBit = 8;  break;
                    case java.util.Calendar.FRIDAY:    dayBit = 4;  break;
                    case java.util.Calendar.SATURDAY:  dayBit = 2;  break;
                    default:                           dayBit = 1;  break;
                }
                long dayStart = cal.getTimeInMillis();
                for (CborCodec.ScheduleBlock b : customBlocks) {
                    if ((b.weekMask & dayBit) == 0) continue;
                    int startMinOfDay = b.startHour * 60 + b.startMin;
                    for (int k = 0; k < b.repeatCount; k++) {
                        long sprayMs = dayStart + (startMinOfDay + (long) k * b.intervalMin) * 60_000L;
                        if (sprayMs >= since && sprayMs <= nowMs) {
                            count++;
                        }
                    }
                }
                cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
            }
            return count;
        }

        public int computeHybridTotalSprays() {
            return totalSprays + manualEstOffset + computeEstCustomSchedSprays(System.currentTimeMillis());
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("mac", mac);
                o.put("colorIndex", colorIndex);
                o.put("refillPct", refillPct);
                o.put("totalSprays", totalSprays);
                o.put("totalRefillSprays", totalRefillSprays);
                o.put("refillStartMs", refillStartMs);
                o.put("manualEstOffset", manualEstOffset);
                o.put("batteryRaw", batteryRaw);
                o.put("lowBattMv", lowBattMv);
                o.put("lastSyncMs", lastSyncMs);
                o.put("lastBattAlertMs", lastBattAlertMs);
                o.put("firmware", firmware);
                o.put("currentStatus", currentStatus);
                o.put("currentInterval", currentInterval);
                o.put("sn0", sprayNow0); o.put("sn10", sprayNow10); o.put("sn20", sprayNow20); o.put("sn40", sprayNow40);
                o.put("sc10", sched10); o.put("sc20", sched20); o.put("sc40", sched40);
                o.put("bt10", btn10); o.put("bt20", btn20); o.put("bt40", btn40);
                JSONArray arr = new JSONArray();
                for (ScheduleItem s : schedules) arr.put(s.toJson());
                o.put("schedules", arr);
            } catch (Exception ignored) {}
            return o;
        }

        public static DeviceItem fromJson(JSONObject o) {
            DeviceItem d = new DeviceItem(
                o.optString("id", UUID.randomUUID().toString()),
                o.optString("name", "Smart Matic"),
                o.optString("mac", ""),
                o.optInt("colorIndex", 0)
            );
            d.refillPct = o.optInt("refillPct", -1);
            d.totalSprays = o.optInt("totalSprays", 0);
            d.totalRefillSprays = Math.max(1, o.optInt("totalRefillSprays", 2200));
            d.refillStartMs = o.optLong("refillStartMs", 0L);
            if (d.refillStartMs <= 0L) d.refillStartMs = System.currentTimeMillis();
            d.manualEstOffset = Math.max(0, o.optInt("manualEstOffset", 0));
            d.batteryRaw = o.optInt("batteryRaw", -1);
            d.lowBattMv = Math.max(1800, o.optInt("lowBattMv", 2600));
            d.lastSyncMs = o.optLong("lastSyncMs", 0L);
            d.lastBattAlertMs = o.optLong("lastBattAlertMs", 0L);
            d.firmware = o.optString("firmware", "");
            d.currentStatus = o.optInt("currentStatus", 0);
            d.currentInterval = o.optInt("currentInterval", 0);
            d.sprayNow0 = o.optInt("sn0", 0); d.sprayNow10 = o.optInt("sn10", 0); d.sprayNow20 = o.optInt("sn20", 0); d.sprayNow40 = o.optInt("sn40", 0);
            d.sched10 = o.optInt("sc10", 0); d.sched20 = o.optInt("sc20", 0); d.sched40 = o.optInt("sc40", 0);
            d.btn10 = o.optInt("bt10", 0); d.btn20 = o.optInt("bt20", 0); d.btn40 = o.optInt("bt40", 0);
            JSONArray arr = o.optJSONArray("schedules");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject so = arr.optJSONObject(i);
                    if (so != null) d.schedules.add(ScheduleItem.fromJson(so));
                }
            }
            return d;
        }
    }

    public static final class ScheduleItem {
        public String id;
        public String label;
        public int startHour;
        public int startMin;
        public int endHour;
        public int endMin;
        public int intervalMin;
        public int weekMask;
        public boolean enabled;

        public ScheduleItem(String id, String label, int sh, int sm, int eh, int em, int iv, int weekMask, boolean enabled) {
            this.id = id;
            this.label = label;
            this.startHour = sh;
            this.startMin = sm;
            this.endHour = eh;
            this.endMin = em;
            this.intervalMin = iv;
            this.weekMask = weekMask & 0x7F;
            this.enabled = enabled;
        }

        public String timeRangeText() {
            return String.format("%02d:%02d – %02d:%02d", startHour, startMin, endHour, endMin);
        }

        public String daysSummary() {
            if ((weekMask & 0x7F) == 0x7F) return "Every day";
            if ((weekMask & 0x7F) == 0x7C) return "Weekdays";
            if ((weekMask & 0x7F) == 0x03) return "Weekends";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 7; i++) {
                if ((weekMask & DAY_BITS[i]) != 0) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(DAY_NAMES[i]);
                }
            }
            return sb.length() == 0 ? "No days" : sb.toString();
        }

        public List<CborCodec.ScheduleBlock> toBlocks(int maxRemaining) {
            List<CborCodec.ScheduleBlock> out = new ArrayList<>();
            if (intervalMin < 1 || intervalMin > 255 || weekMask == 0 || maxRemaining <= 0) return out;
            int sTotal = startHour * 60 + startMin;
            int eTotal = endHour * 60 + endMin;
            if (eTotal > sTotal) {
                splitWindow(out, weekMask, sTotal, eTotal, intervalMin, maxRemaining);
            } else if (eTotal < sTotal) {
                splitWindow(out, weekMask, sTotal, 23 * 60 + 59, intervalMin, maxRemaining);
                splitWindow(out, weekMask, 0, eTotal, intervalMin, maxRemaining - out.size());
            } else {
                splitWindow(out, weekMask, 0, 23 * 60 + 59, intervalMin, maxRemaining);
            }
            return out;
        }

        private static void splitWindow(List<CborCodec.ScheduleBlock> out, int mask, int sMin, int eMin, int iv, int cap) {
            int cur = sMin;
            while (cur + iv <= eMin && cap > 0) {
                int reps = Math.min(255, (eMin - cur) / iv);
                if (reps <= 0) break;
                out.add(new CborCodec.ScheduleBlock(mask, cur / 60, cur % 60, reps, iv));
                cur += reps * iv;
                cap--;
            }
        }

        public int dailySprays() {
            int total = 0;
            for (CborCodec.ScheduleBlock b : toBlocks(12)) total += b.repeatCount;
            return total;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("label", label);
                o.put("sh", startHour);
                o.put("sm", startMin);
                o.put("eh", endHour);
                o.put("em", endMin);
                o.put("iv", intervalMin);
                o.put("mask", weekMask);
                o.put("enabled", enabled);
            } catch (Exception ignored) {}
            return o;
        }

        public static ScheduleItem fromJson(JSONObject o) {
            return new ScheduleItem(
                o.optString("id", UUID.randomUUID().toString()),
                o.optString("label", "Custom Schedule"),
                o.optInt("sh", 9),
                o.optInt("sm", 0),
                o.optInt("eh", 21),
                o.optInt("em", 0),
                o.optInt("iv", 15),
                o.optInt("mask", 0x7F),
                o.optBoolean("enabled", true)
            );
        }
    }
}
