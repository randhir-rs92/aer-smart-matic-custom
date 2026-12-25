package com.custom.aersmart;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Global background auto-sync configuration (interval in hours + optional preferred time of day).
 */
public final class SyncPrefs {
    private static final String PREFS = "aer_sync_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_INTERVAL_HOURS = "interval_hours";
    private static final String KEY_PREF_HOUR = "pref_hour";
    private static final String KEY_PREF_MIN = "pref_min";
    private static final String KEY_USE_TIME = "use_time";

    public final boolean enabled;
    public final int intervalHours;
    public final int prefHour;
    public final int prefMin;
    public final boolean usePreferredTime;

    public SyncPrefs(boolean enabled, int intervalHours, int prefHour, int prefMin, boolean usePreferredTime) {
        this.enabled = enabled;
        this.intervalHours = Math.max(1, Math.min(168, intervalHours));
        this.prefHour = Math.max(0, Math.min(23, prefHour));
        this.prefMin = Math.max(0, Math.min(59, prefMin));
        this.usePreferredTime = usePreferredTime;
    }

    public static SyncPrefs load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new SyncPrefs(
            sp.getBoolean(KEY_ENABLED, true),
            sp.getInt(KEY_INTERVAL_HOURS, 24),
            sp.getInt(KEY_PREF_HOUR, 9),
            sp.getInt(KEY_PREF_MIN, 0),
            sp.getBoolean(KEY_USE_TIME, true)
        );
    }

    public static void save(Context ctx, SyncPrefs p) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, p.enabled)
            .putInt(KEY_INTERVAL_HOURS, p.intervalHours)
            .putInt(KEY_PREF_HOUR, p.prefHour)
            .putInt(KEY_PREF_MIN, p.prefMin)
            .putBoolean(KEY_USE_TIME, p.usePreferredTime)
            .apply();
    }

    public String summary() {
        if (!enabled) return "Off";
        String iv = intervalHours == 24 ? "24h" : (intervalHours + "h");
        if (usePreferredTime) {
            return String.format(Locale.US, "Every %s · from %02d:%02d", iv, prefHour, prefMin);
        }
        return "Every " + iv + " (any time)";
    }
}
