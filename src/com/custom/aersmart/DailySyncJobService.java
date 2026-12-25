package com.custom.aersmart;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Periodically checks saved machines and silently syncs any machine due per SyncPrefs
 * (customizable interval in hours + optional preferred start time of day) when phone is nearby.
 * LED blink-on-ACK is disabled during background syncs to save battery.
 */
@SuppressLint("MissingPermission")
public class DailySyncJobService extends JobService {
    private static final int JOB_ID = 2401;
    private static final long DEVICE_TIMEOUT_MS = 12_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BleController ble;
    private boolean cancelled = false;

    public static void scheduleIfNeeded(Context ctx) {
        SyncPrefs prefs = SyncPrefs.load(ctx);
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!prefs.enabled) {
            js.cancel(JOB_ID);
            return;
        }
        for (JobInfo info : js.getAllPendingJobs()) {
            if (info.getId() == JOB_ID) return;
        }
        reschedule(ctx);
    }

    public static void reschedule(Context ctx) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        js.cancel(JOB_ID);

        SyncPrefs prefs = SyncPrefs.load(ctx);
        if (!prefs.enabled) return;

        // Check periodically (15 min minimum on Android) so preferred time windows fire promptly
        long checkPeriodMs = prefs.intervalHours <= 6 ? 30L * 60L * 1000L : 60L * 60L * 1000L;
        if (prefs.usePreferredTime && prefs.intervalHours >= 24) {
            checkPeriodMs = 30L * 60L * 1000L;
        }
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, DailySyncJobService.class))
            .setPeriodic(checkPeriodMs)
            .setPersisted(true)
            .setRequiresBatteryNotLow(true)
            .build();
        try {
            js.schedule(job);
        } catch (Exception ignored) {}
    }

    private boolean isDueNow(Models.DeviceItem d, SyncPrefs prefs, long nowMs) {
        long intervalMs = prefs.intervalHours * 3600_000L;
        if (prefs.usePreferredTime) {
            Calendar prefToday = Calendar.getInstance();
            prefToday.setTimeInMillis(nowMs);
            prefToday.set(Calendar.HOUR_OF_DAY, prefs.prefHour);
            prefToday.set(Calendar.MINUTE, prefs.prefMin);
            prefToday.set(Calendar.SECOND, 0);
            prefToday.set(Calendar.MILLISECOND, 0);

            if (prefs.intervalHours >= 24) {
                // Daily+ mode: sync once we've reached preferred time, if not synced since then
                // and at least (interval - 2h) has elapsed since previous sync.
                long windowStart = prefToday.getTimeInMillis();
                if (nowMs < windowStart) return false;
                if (d.lastSyncMs >= windowStart) return false;
                return d.lastSyncMs <= 0L || (nowMs - d.lastSyncMs) >= (intervalMs - 2L * 3600_000L);
            } else {
                // Sub-daily mode: anchor eligible window from preferred time onward
                int nowMin = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60 + Calendar.getInstance().get(Calendar.MINUTE);
                int prefMin = prefs.prefHour * 60 + prefs.prefMin;
                if (nowMin < prefMin) return false;
                return d.lastSyncMs <= 0L || (nowMs - d.lastSyncMs) >= intervalMs;
            }
        }
        return d.lastSyncMs <= 0L || (nowMs - d.lastSyncMs) >= intervalMs;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        cancelled = false;
        SyncPrefs prefs = SyncPrefs.load(this);
        if (!prefs.enabled) return false;
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            return false;
        }

        long now = System.currentTimeMillis();
        List<Models.DeviceItem> due = new ArrayList<>();
        for (Models.DeviceItem d : DeviceStore.load(this)) {
            if (isDueNow(d, prefs, now)) {
                due.add(d);
            }
        }
        if (due.isEmpty()) return false;

        syncNext(params, due, 0);
        return true;
    }

    private void syncNext(JobParameters params, List<Models.DeviceItem> due, int idx) {
        if (cancelled || idx >= due.size()) {
            cleanup();
            jobFinished(params, false);
            return;
        }
        final Models.DeviceItem device = due.get(idx);
        final boolean[] done = {false};

        cleanup();
        ble = new BleController(this, new BleController.Listener() {
            @Override public void onStateChanged(boolean connected, String status) {}
            @Override public void onLog(String message) {}

            @Override
            public void onResponse(CborCodec.DecodedResponse r) {
                if (done[0] || r.mT != 157 || r.ack != 200) return;
                done[0] = true;
                device.batteryRaw = r.batteryRaw;
                if (!r.firmware.isEmpty()) device.firmware = r.firmware;
                device.currentStatus = r.currentStatus;
                device.currentInterval = r.currentInterval();
                device.sprayNow0 = r.sprayNow0; device.sprayNow10 = r.sprayNow10;
                device.sprayNow20 = r.sprayNow20; device.sprayNow40 = r.sprayNow40;
                device.sched10 = r.sched10; device.sched20 = r.sched20; device.sched40 = r.sched40;
                device.btn10 = r.btn10; device.btn20 = r.btn20; device.btn40 = r.btn40;
                int tot = r.totalSprays();
                if (tot > 0) device.totalSprays = tot;
                device.lastSyncMs = System.currentTimeMillis();
                device.refillPct = device.computeRefillPct(device.computeHybridTotalSprays());
                DeviceStore.upsert(DailySyncJobService.this, device);
                Alerts.checkBattery(DailySyncJobService.this, device, false);

                handler.postDelayed(() -> syncNext(params, due, idx + 1), 600);
            }
        });
        ble.connect(device.mac, () ->
            ble.write(CborCodec.ACTION_UUID, CborCodec.encodeFetchStatus(157), "bgFetchStatus")
        );

        handler.postDelayed(() -> {
            if (!done[0]) {
                done[0] = true;
                syncNext(params, due, idx + 1);
            }
        }, DEVICE_TIMEOUT_MS);
    }

    private void cleanup() {
        if (ble != null) {
            ble.clearPending();
            ble.disconnect();
            ble = null;
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        cancelled = true;
        handler.removeCallbacksAndMessages(null);
        cleanup();
        return true;
    }
}
