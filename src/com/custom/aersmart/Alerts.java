package com.custom.aersmart;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Locale;

public final class Alerts {
    private static final String CHANNEL_ID = "aer_battery_alerts";
    private static final long ALERT_COOLDOWN_MS = 24L * 60L * 60L * 1000L;

    private Alerts() {}

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
            CHANNEL_ID,
            "Battery Voltage Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        );
        ch.setDescription("Alerts when a Smart Matic dispenser battery drops below threshold");
        nm.createNotificationChannel(ch);
    }

    /** Normalized battery millivolts (returns -1 if unavailable). */
    public static int toMillivolts(int raw) {
        if (raw <= 0) return -1;
        if (raw >= 1000) return raw;
        if (raw >= 100) return raw * 10;
        return -1;
    }

    public static String formatBattery(int raw) {
        int mv = toMillivolts(raw);
        if (mv < 0) return raw > 0 ? String.valueOf(raw) : "--";
        return String.format(Locale.US, "%.2fV", mv / 1000f);
    }

    public static void checkBattery(Context ctx, Models.DeviceItem device, boolean forceNotify) {
        int mv = toMillivolts(device.batteryRaw);
        if (mv < 0 || mv >= device.lowBattMv) return;
        long now = System.currentTimeMillis();
        if (!forceNotify && (now - device.lastBattAlertMs) < ALERT_COOLDOWN_MS) return;

        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent open = new Intent(ctx, DeviceDetailActivity.class);
        open.putExtra("device_id", device.id);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
            ctx,
            device.id.hashCode(),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        boolean critical = mv < 2400;
        String title = (critical ? "Critical Battery: " : "Low Battery: ") + device.name;
        String text = String.format(Locale.US, "%.2fV (below %.2fV alert). Replace AA batteries soon.",
            mv / 1000f, device.lowBattMv / 1000f);

        Notification n = new Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build();

        nm.notify(device.id.hashCode(), n);
        device.lastBattAlertMs = now;
        DeviceStore.upsert(ctx, device);
    }
}
