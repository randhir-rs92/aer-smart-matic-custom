package com.custom.aersmart;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class DeviceDetailActivity extends Activity implements BleController.Listener {
    private static final int[] PRESET_MINUTES = {5, 10, 15, 20, 30, 40, 45, 60, 90, 120};
    private static final int THEME_DISCONNECTED = 0xFFFBBF24;      // Yellow / Amber
    private static final int THEME_DISCONNECTED_DIM = 0xFF3B3114;
    private static final int THEME_CONNECTED = 0xFF22C55E;         // Green
    private static final int THEME_CONNECTED_DIM = 0xFF143A26;
    private static final int COLOR_BG_DARK = 0xFF0F1720;
    private static final int COLOR_SURFACE_ALT = 0xFF223042;
    private static final int COLOR_BORDER = 0xFF2B3B4E;

    private Models.DeviceItem device;
    private BleController ble;
    private String lastDeviceClock = "";
    private boolean isConnectedTheme = false;
    private int currentTab = 0;

    private TextView tvDetailName, tvDetailStatus, tvRefillPct, tvBattery, tvFirmware, tvTotalSprays, tvCounters, tvLastSpray;
    private TextView tvSchSummary, tvSchEmpty, tvDetailLog;
    private TextView tabControl, tabSchedules, tabLog;
    private View panelControl, panelSchedules, panelLog;
    private Button btnDetailConnect;
    private ProgressBar pbRefill;
    private LinearLayout llSchedules;
    private ScrollView svLog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_device_detail);

        String id = getIntent().getStringExtra("device_id");
        device = id != null ? DeviceStore.findById(this, id) : null;
        if (device == null) {
            finish();
            return;
        }
        ble = new BleController(this, this);

        tvDetailName = findViewById(R.id.tvDetailName);
        tvDetailStatus = findViewById(R.id.tvDetailStatus);
        btnDetailConnect = findViewById(R.id.btnDetailConnect);
        tvRefillPct = findViewById(R.id.tvRefillPct);
        pbRefill = findViewById(R.id.pbRefill);
        tvBattery = findViewById(R.id.tvBattery);
        tvFirmware = findViewById(R.id.tvFirmware);
        tvTotalSprays = findViewById(R.id.tvTotalSprays);
        tvCounters = findViewById(R.id.tvCounters);
        tvLastSpray = findViewById(R.id.tvLastSpray);
        tvSchSummary = findViewById(R.id.tvSchSummary);
        tvSchEmpty = findViewById(R.id.tvSchEmpty);
        llSchedules = findViewById(R.id.llSchedules);
        tvDetailLog = findViewById(R.id.tvDetailLog);
        svLog = findViewById(R.id.svLog);

        tabControl = findViewById(R.id.tabControl);
        tabSchedules = findViewById(R.id.tabSchedules);
        tabLog = findViewById(R.id.tabLog);
        panelControl = findViewById(R.id.panelControl);
        panelSchedules = findViewById(R.id.panelSchedules);
        panelLog = findViewById(R.id.panelLog);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.llTitleArea).setOnClickListener(v -> showRenameDialog());
        findViewById(R.id.btnRenameDevice).setOnClickListener(v -> showRenameDialog());

        btnDetailConnect.setOnClickListener(v -> {
            if (ble.isReady()) ble.disconnect();
            else ble.connect(device.mac, this::fetchStatusAndClock);
        });

        tabControl.setOnClickListener(v -> selectTab(0));
        tabSchedules.setOnClickListener(v -> selectTab(1));
        tabLog.setOnClickListener(v -> selectTab(2));

        // Control tab actions
        findViewById(R.id.btnFetchStatus).setOnClickListener(v ->
            ble.connect(device.mac, this::fetchStatusAndClock));

        findViewById(R.id.btnResetRefill).setOnClickListener(v ->
            new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Reset Refill Level?")
                .setMessage("Resets both the dispenser counter and the custom-interval tracker back to 100% (" + device.totalRefillSprays + " sprays).")
                .setPositiveButton("Reset", (d, w) -> ble.connect(device.mac, () -> {
                    ble.write(CborCodec.ACTION_UUID, CborCodec.encodeRefillReset(155), "refillReset");
                    device.refillPct = 100;
                    device.totalSprays = 0;
                    device.manualEstOffset = 0;
                    device.refillStartMs = System.currentTimeMillis();
                    save();
                    renderStatus();
                }))
                .setNegativeButton("Cancel", null)
                .show());

        findViewById(R.id.btnDetailSprayNow).setOnClickListener(v ->
            ble.connect(device.mac, () -> {
                ble.write(CborCodec.ACTION_UUID, CborCodec.encodeSprayNow(154, 0), "sprayNow(0)");
                ble.postDelayed(() -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeFetchStatus(157), "fetchStatus"), 2500);
            }));

        findViewById(R.id.btnMode10).setOnClickListener(v -> setOfficialMode(10));
        findViewById(R.id.btnMode20).setOnClickListener(v -> setOfficialMode(20));
        findViewById(R.id.btnMode40).setOnClickListener(v -> setOfficialMode(40));

        findViewById(R.id.btnStopSpray).setOnClickListener(v ->
            ble.connect(device.mac, () -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeStopSpray(156), "stopSpray")));

        findViewById(R.id.btnSyncClock).setOnClickListener(v ->
            ble.connect(device.mac, () -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeSetTime(152), "setTime")));

        // Schedules tab actions
        findViewById(R.id.btnAddSchedule).setOnClickListener(v -> showScheduleEditor(null));
        findViewById(R.id.btnPresets).setOnClickListener(v -> showPresetsDialog());
        findViewById(R.id.btnPushAll).setOnClickListener(v -> pushActiveSchedules());
        findViewById(R.id.btnRetrieveSch).setOnClickListener(v ->
            ble.connect(device.mac, () -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeRetrieveSchedule(159), "retrieveSchedule")));
        findViewById(R.id.btnPauseSch).setOnClickListener(v ->
            ble.connect(device.mac, () -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeStopAllSchedules(156), "pauseAllSchedules")));
        findViewById(R.id.btnResumeSch).setOnClickListener(v ->
            ble.connect(device.mac, () -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeRestartAllSchedules(162), "resumeAllSchedules")));
        findViewById(R.id.btnClearAllSch).setOnClickListener(v ->
            new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Clear Device Schedules?")
                .setMessage("Sends removeSchedule & stopSpray to the machine (keeps your saved list in the app).")
                .setPositiveButton("Clear Device", (d, w) -> ble.connect(device.mac, () -> {
                    ble.write(CborCodec.ACTION_UUID, CborCodec.encodeRemoveSchedule(158), "removeSchedule");
                    ble.postDelayed(() -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeStopSpray(156), "stopSpray"), 700);
                }))
                .setNegativeButton("Cancel", null)
                .show());

        findViewById(R.id.btnDetailClearLog).setOnClickListener(v -> tvDetailLog.setText(""));

        renderHeader();
        renderStatus();
        renderSchedules();
        applyConnectionTheme(false);
        // Auto-connect & fetch live status + clock on open
        ble.connect(device.mac, this::fetchStatusAndClock);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ble.clearPending();
        ble.disconnect();
    }

    private void fetchStatusAndClock() {
        ble.write(CborCodec.ACTION_UUID, CborCodec.encodeFetchStatus(157), "fetchStatus");
        ble.postDelayed(() -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeGetTime(164), "getTime"), 700);
    }

    private void save() {
        DeviceStore.upsert(this, device);
    }

    private void setOfficialMode(int min) {
        ble.connect(device.mac, () -> {
            ble.write(CborCodec.ACTION_UUID, CborCodec.encodeSprayNow(154, min), "autoMode(" + min + "m)");
            device.currentInterval = min;
            save();
            renderStatus();
            toast("Auto mode set to " + min + " min");
        });
    }

    private void selectTab(int idx) {
        currentTab = idx;
        panelControl.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        panelSchedules.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        panelLog.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        styleTabs();
    }

    private int activeAccent() {
        return isConnectedTheme ? THEME_CONNECTED : THEME_DISCONNECTED;
    }

    private int activeAccentDim() {
        return isConnectedTheme ? THEME_CONNECTED_DIM : THEME_DISCONNECTED_DIM;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private void styleTabs() {
        int accent = activeAccent();
        TextView[] tabs = {tabControl, tabSchedules, tabLog};
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == currentTab;
            if (active) {
                tabs[i].setBackground(roundRect(accent, 0, 10, 0));
                tabs[i].setTextColor(COLOR_BG_DARK);
            } else {
                tabs[i].setBackground(null);
                tabs[i].setTextColor(getColor(R.color.text_secondary));
            }
        }
    }

    private void applyConnectionTheme(boolean connected) {
        isConnectedTheme = connected;
        int accent = activeAccent();
        int dim = activeAccentDim();

        // Status text + Connect button
        tvDetailStatus.setTextColor(accent);
        btnDetailConnect.setTextColor(accent);
        btnDetailConnect.setBackground(roundRect(dim, accent, 12, 1));

        // Tabs
        styleTabs();

        // Primary action buttons
        Button bSpray = findViewById(R.id.btnDetailSprayNow);
        bSpray.setBackground(roundRect(accent, 0, 12, 0));
        bSpray.setTextColor(COLOR_BG_DARK);

        Button bPush = findViewById(R.id.btnPushAll);
        bPush.setBackground(roundRect(accent, 0, 12, 0));
        bPush.setTextColor(COLOR_BG_DARK);

        Button bAdd = findViewById(R.id.btnAddSchedule);
        bAdd.setBackground(roundRect(accent, 0, 12, 0));
        bAdd.setTextColor(COLOR_BG_DARK);

        // Refill percentage & progress bar
        tvRefillPct.setTextColor(accent);
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{
            roundRect(COLOR_BG_DARK, 0, 8, 0),
            new ClipDrawable(roundRect(accent, 0, 8, 0), Gravity.START, ClipDrawable.HORIZONTAL)
        });
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        pbRefill.setProgressDrawable(layers);
        int p = pbRefill.getProgress();
        pbRefill.setProgress(0);
        pbRefill.setProgress(p);

        // Schedule list time accents
        renderSchedules();
        // Log clear link
        ((TextView) findViewById(R.id.btnDetailClearLog)).setTextColor(accent);
    }

    private void renderHeader() {
        tvDetailName.setText(device.name);
        String syncStr = device.lastSyncMs > 0
            ? new SimpleDateFormat("dd MMM HH:mm", Locale.US).format(new Date(device.lastSyncMs))
            : "never";
        tvLastSpray.setText("MAC: " + device.mac
            + (lastDeviceClock.isEmpty() ? "" : "  ·  Clock: " + lastDeviceClock)
            + "\nLast sync: " + syncStr + "  ·  Auto-sync: " + SyncPrefs.load(this).summary());
    }

    private void renderStatus() {
        int estCustom = device.computeEstCustomSchedSprays(System.currentTimeMillis());
        int hybridTotal = device.totalSprays + device.manualEstOffset + estCustom;
        if (device.refillPct >= 0 || hybridTotal > 0) {
            int pct = device.computeRefillPct(hybridTotal);
            tvRefillPct.setText(pct + "%");
            pbRefill.setProgress(pct);
        } else {
            tvRefillPct.setText("--%");
            pbRefill.setProgress(0);
        }
        int mv = Alerts.toMillivolts(device.batteryRaw);
        if (mv > 0) {
            String battTag = mv < 2400 ? " (Critical!)" : (mv < device.lowBattMv ? " (Low)" : "");
            tvBattery.setText("Batt: " + Alerts.formatBattery(device.batteryRaw) + battTag);
            tvBattery.setTextColor(mv < 2400 ? 0xFFEF5350 : (mv < device.lowBattMv ? 0xFFFBBF24 : getColor(R.color.text_secondary)));
        } else {
            tvBattery.setText("Batt: --");
            tvBattery.setTextColor(getColor(R.color.text_secondary));
        }
        tvFirmware.setText("FW: " + (device.firmware.isEmpty() ? "--" : device.firmware));
        tvTotalSprays.setText("Est: " + hybridTotal + "/" + device.totalRefillSprays);
        if (device.totalSprays > 0 || device.currentStatus > 0 || estCustom > 0 || device.manualEstOffset > 0) {
            String sinceStr = device.refillStartMs > 0
                ? new SimpleDateFormat("dd MMM HH:mm", Locale.US).format(new Date(device.refillStartMs))
                : "--";
            tvCounters.setText(String.format(Locale.US,
                "Device: %d  |  Custom(est): +%d  |  Offset: +%d\nManual 0/10/20/40: %d/%d/%d/%d  |  Btn: %d/%d/%d\nSched 10/20/40: %d/%d/%d  (est since %s)",
                device.totalSprays, estCustom, device.manualEstOffset,
                device.sprayNow0, device.sprayNow10, device.sprayNow20, device.sprayNow40,
                device.btn10, device.btn20, device.btn40,
                device.sched10, device.sched20, device.sched40,
                sinceStr));
        }
        renderHeader();
    }

    private void renderSchedules() {
        llSchedules.removeAllViews();
        tvSchEmpty.setVisibility(device.schedules.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inf = LayoutInflater.from(this);

        int activeCount = 0;
        int totalBlocks = 0;
        int totalDaily = 0;

        for (Models.ScheduleItem s : device.schedules) {
            if (s.enabled) {
                activeCount++;
                totalBlocks += s.toBlocks(CborCodec.MAX_BLOCKS).size();
                totalDaily += s.dailySprays();
            }
            View card = inf.inflate(R.layout.item_schedule, llSchedules, false);
            ((TextView) card.findViewById(R.id.tvSchLabel)).setText(s.label);
            TextView tvTime = card.findViewById(R.id.tvSchTime);
            tvTime.setText(s.timeRangeText() + "  ·  Every " + s.intervalMin + "m");
            tvTime.setTextColor(activeAccent());
            int sprays = s.dailySprays();
            ((TextView) card.findViewById(R.id.tvSchDays)).setText(s.daysSummary() + " · " + sprays + " sprays/day");

            Switch sw = card.findViewById(R.id.swSchEnabled);
            sw.setChecked(s.enabled);
            sw.setOnCheckedChangeListener((b, isChecked) -> {
                s.enabled = isChecked;
                save();
                renderSchedules();
            });

            TextView btnEdit = card.findViewById(R.id.btnSchEdit);
            btnEdit.setTextColor(activeAccent());
            btnEdit.setOnClickListener(v -> showScheduleEditor(s));
            card.findViewById(R.id.btnSchDelete).setOnClickListener(v -> {
                device.schedules.remove(s);
                save();
                renderSchedules();
            });
            llSchedules.addView(card);
        }

        String daysText = totalDaily > 0 ? (" · ~" + Math.max(1, device.totalRefillSprays / totalDaily) + "d/refill") : "";
        tvSchSummary.setText(activeCount + " active · " + totalBlocks + "/12 blk · " + totalDaily + "/day" + daysText);
    }

    private void showPresetsDialog() {
        String[] labels = {
            "Morning Fresh (07:00–10:00 · 15m · Daily)",
            "Work Hours (09:00–18:00 · 30m · Weekdays)",
            "Evening Relax (18:00–23:00 · 25m · Daily)",
            "All Day Light (08:00–22:00 · 60m · Daily)",
            "Weekend Boost (10:00–22:00 · 45m · Weekends)"
        };
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Add Preset Schedule")
            .setItems(labels, (d, which) -> {
                Models.ScheduleItem s;
                switch (which) {
                    case 0: s = new Models.ScheduleItem(uid(), "Morning Fresh", 7, 0, 10, 0, 15, 0x7F, true); break;
                    case 1: s = new Models.ScheduleItem(uid(), "Work Hours", 9, 0, 18, 0, 30, 0x7C, true); break;
                    case 2: s = new Models.ScheduleItem(uid(), "Evening Relax", 18, 0, 23, 0, 25, 0x7F, true); break;
                    case 3: s = new Models.ScheduleItem(uid(), "All Day Light", 8, 0, 22, 0, 60, 0x7F, true); break;
                    default: s = new Models.ScheduleItem(uid(), "Weekend Boost", 10, 0, 22, 0, 45, 0x03, true); break;
                }
                device.schedules.add(s);
                save();
                renderSchedules();
                toast("Added " + s.label);
            })
            .show();
    }

    private void showScheduleEditor(Models.ScheduleItem existing) {
        final int[] sh = {existing != null ? existing.startHour : 9};
        final int[] sm = {existing != null ? existing.startMin : 0};
        final int[] eh = {existing != null ? existing.endHour : 21};
        final int[] em = {existing != null ? existing.endMin : 0};
        final boolean[] days = new boolean[7];
        int initMask = existing != null ? existing.weekMask : 0x7F;
        for (int i = 0; i < 7; i++) days[i] = (initMask & Models.DAY_BITS[i]) != 0;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(4));

        EditText etLabel = new EditText(this);
        etLabel.setHint("Label (e.g. Evening)");
        etLabel.setText(existing != null ? existing.label : "");
        etLabel.setTextColor(getColor(R.color.text_primary));
        etLabel.setHintTextColor(getColor(R.color.text_secondary));
        etLabel.setSingleLine(true);
        root.addView(etLabel);

        // Start / End time row
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(0, dp(10), 0, 0);
        Button bStart = new Button(this);
        bStart.setBackgroundResource(R.drawable.bg_input);
        bStart.setTextColor(getColor(R.color.text_primary));
        bStart.setText(String.format(Locale.US, "Start %02d:%02d", sh[0], sm[0]));
        LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lpS.setMargins(0, 0, dp(6), 0);
        bStart.setLayoutParams(lpS);
        bStart.setOnClickListener(v -> new TimePickerDialog(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK, (tp, h, m) -> {
            sh[0] = h; sm[0] = m;
            bStart.setText(String.format(Locale.US, "Start %02d:%02d", h, m));
        }, sh[0], sm[0], true).show());

        Button bEnd = new Button(this);
        bEnd.setBackgroundResource(R.drawable.bg_input);
        bEnd.setTextColor(getColor(R.color.text_primary));
        bEnd.setText(String.format(Locale.US, "End %02d:%02d", eh[0], em[0]));
        LinearLayout.LayoutParams lpE = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lpE.setMargins(dp(6), 0, 0, 0);
        bEnd.setLayoutParams(lpE);
        bEnd.setOnClickListener(v -> new TimePickerDialog(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK, (tp, h, m) -> {
            eh[0] = h; em[0] = m;
            bEnd.setText(String.format(Locale.US, "End %02d:%02d", h, m));
        }, eh[0], em[0], true).show());
        timeRow.addView(bStart);
        timeRow.addView(bEnd);
        root.addView(timeRow);

        // Interval row
        LinearLayout ivRow = new LinearLayout(this);
        ivRow.setOrientation(LinearLayout.HORIZONTAL);
        ivRow.setGravity(Gravity.CENTER_VERTICAL);
        ivRow.setPadding(0, dp(12), 0, 0);
        TextView lblIv = new TextView(this);
        lblIv.setText("Interval (minutes, 1–255)");
        lblIv.setTextColor(getColor(R.color.text_secondary));
        lblIv.setTextSize(13);
        lblIv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        EditText etIv = new EditText(this);
        etIv.setText(String.valueOf(existing != null ? existing.intervalMin : 15));
        etIv.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etIv.setGravity(Gravity.CENTER);
        etIv.setTextColor(getColor(R.color.accent));
        etIv.setBackgroundResource(R.drawable.bg_input);
        etIv.setLayoutParams(new LinearLayout.LayoutParams(dp(74), dp(40)));
        ivRow.addView(lblIv);
        ivRow.addView(etIv);
        root.addView(ivRow);

        // Quick interval chips
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setPadding(0, dp(8), 0, 0);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        List<TextView> chips = new ArrayList<>();
        for (int min : PRESET_MINUTES) {
            TextView tv = new TextView(this);
            tv.setText(min + "m");
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(10), dp(6), dp(10), dp(6));
            tv.setTag(min);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, 0, dp(5), 0);
            tv.setLayoutParams(clp);
            tv.setOnClickListener(v -> etIv.setText(String.valueOf(min)));
            chipRow.addView(tv);
            chips.add(tv);
        }
        Runnable refreshChips = () -> {
            int cur = parseSafe(etIv.getText().toString(), -1);
            for (TextView tv : chips) {
                boolean active = ((Integer) tv.getTag()) == cur;
                tv.setBackgroundResource(active ? R.drawable.bg_chip_active : R.drawable.bg_chip);
                tv.setTextColor(getColor(active ? R.color.accent : R.color.text_secondary));
            }
        };
        refreshChips.run();
        etIv.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { refreshChips.run(); }
        });
        hsv.addView(chipRow);
        root.addView(hsv);

        // Day buttons
        LinearLayout dayRow = new LinearLayout(this);
        dayRow.setOrientation(LinearLayout.HORIZONTAL);
        dayRow.setPadding(0, dp(12), 0, dp(4));
        List<TextView> dayBtns = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(Models.DAY_SHORT[i]);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            dlp.setMargins(dp(2), 0, dp(2), 0);
            tv.setLayoutParams(dlp);
            tv.setOnClickListener(v -> {
                days[idx] = !days[idx];
                tv.setBackgroundResource(days[idx] ? R.drawable.bg_chip_active : R.drawable.bg_chip);
                tv.setTextColor(getColor(days[idx] ? R.color.accent : R.color.text_secondary));
            });
            tv.setBackgroundResource(days[i] ? R.drawable.bg_chip_active : R.drawable.bg_chip);
            tv.setTextColor(getColor(days[i] ? R.color.accent : R.color.text_secondary));
            dayRow.addView(tv);
            dayBtns.add(tv);
        }
        root.addView(dayRow);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(existing != null ? "Edit Schedule" : "New Custom Schedule")
            .setView(root)
            .setPositiveButton("Save", (d, w) -> {
                int iv = parseSafe(etIv.getText().toString(), -1);
                if (iv < 1 || iv > 255) {
                    toast("Interval must be 1–255 minutes");
                    return;
                }
                int mask = 0;
                for (int i = 0; i < 7; i++) if (days[i]) mask |= Models.DAY_BITS[i];
                if (mask == 0) {
                    toast("Pick at least one day");
                    return;
                }
                String label = etLabel.getText().toString().trim();
                if (label.isEmpty()) label = "Every " + iv + " min";
                if (existing != null) {
                    existing.label = label;
                    existing.startHour = sh[0]; existing.startMin = sm[0];
                    existing.endHour = eh[0]; existing.endMin = em[0];
                    existing.intervalMin = iv;
                    existing.weekMask = mask;
                } else {
                    device.schedules.add(new Models.ScheduleItem(uid(), label, sh[0], sm[0], eh[0], em[0], iv, mask, true));
                }
                save();
                renderSchedules();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void pushActiveSchedules() {
        List<CborCodec.ScheduleBlock> allBlocks = new ArrayList<>();
        int minInterval = 999;
        boolean anyCustom = false;
        for (Models.ScheduleItem s : device.schedules) {
            if (!s.enabled) continue;
            if (s.intervalMin < minInterval) minInterval = s.intervalMin;
            if (s.intervalMin != 10 && s.intervalMin != 20 && s.intervalMin != 40) anyCustom = true;
            int rem = CborCodec.MAX_BLOCKS - allBlocks.size();
            if (rem <= 0) break;
            allBlocks.addAll(s.toBlocks(rem));
        }
        if (allBlocks.isEmpty()) {
            toast("Enable at least one schedule first");
            return;
        }
        final boolean hasCustom = anyCustom;
        Runnable doPush = () -> ble.connect(device.mac, () -> {
            ble.write(CborCodec.ACTION_UUID, CborCodec.encodeSetTime(152), "setTime");
            ble.postDelayed(() -> ble.write(CborCodec.ACTION_UUID, CborCodec.encodeRemoveSchedule(158), "removeSchedule"), 700);
            final byte[] payload = CborCodec.encodeSchedules(160, allBlocks);
            ble.postDelayed(() -> {
                boolean ok = ble.write(CborCodec.SCHED_UUID, payload, "setSchedules(" + allBlocks.size() + " blocks)");
                if (ok) toast("Pushed " + allBlocks.size() + " schedule block(s)!");
            }, 1800);
        });
        if (minInterval < 5) {
            new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Short interval warning (" + minInterval + "m)")
                .setMessage("One of your active schedules sprays under every 5 minutes and will empty a refill quickly. Push anyway?")
                .setPositiveButton("Push Anyway", (d, w) -> doPush.run())
                .setNegativeButton("Cancel", null)
                .show();
        } else {
            doPush.run();
        }
    }

    private void showRenameDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);

        TextView lblName = new TextView(this);
        lblName.setText("Machine Name");
        lblName.setTextColor(getColor(R.color.text_secondary));
        lblName.setTextSize(12);
        box.addView(lblName);

        EditText et = new EditText(this);
        et.setText(device.name);
        et.setTextColor(getColor(R.color.text_primary));
        et.setSingleLine(true);
        box.addView(et);

        TextView lblCap = new TextView(this);
        lblCap.setText("Refill Capacity (sprays, default 2200)");
        lblCap.setTextColor(getColor(R.color.text_secondary));
        lblCap.setTextSize(12);
        lblCap.setPadding(0, dp(10), 0, 0);
        box.addView(lblCap);

        EditText etCap = new EditText(this);
        etCap.setText(String.valueOf(device.totalRefillSprays));
        etCap.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etCap.setTextColor(getColor(R.color.text_primary));
        etCap.setSingleLine(true);
        box.addView(etCap);

        TextView lblOff = new TextView(this);
        lblOff.setText("Extra Used Sprays Offset (for missed past sprays)");
        lblOff.setTextColor(getColor(R.color.text_secondary));
        lblOff.setTextSize(12);
        lblOff.setPadding(0, dp(10), 0, 0);
        box.addView(lblOff);

        EditText etOff = new EditText(this);
        etOff.setText(String.valueOf(device.manualEstOffset));
        etOff.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etOff.setTextColor(getColor(R.color.text_primary));
        etOff.setSingleLine(true);
        box.addView(etOff);

        TextView lblBatt = new TextView(this);
        lblBatt.setText("Low Battery Alert (mV, default 2600 = 2.60V)");
        lblBatt.setTextColor(getColor(R.color.text_secondary));
        lblBatt.setTextSize(12);
        lblBatt.setPadding(0, dp(10), 0, 0);
        box.addView(lblBatt);

        EditText etBatt = new EditText(this);
        etBatt.setText(String.valueOf(device.lowBattMv));
        etBatt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etBatt.setTextColor(getColor(R.color.text_primary));
        etBatt.setSingleLine(true);
        box.addView(etBatt);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Edit Machine")
            .setView(box)
            .setPositiveButton("Save", (d, w) -> {
                String n = et.getText().toString().trim();
                if (!n.isEmpty()) device.name = n;
                int cap = parseSafe(etCap.getText().toString(), 2200);
                if (cap >= 1) device.totalRefillSprays = cap;
                int off = parseSafe(etOff.getText().toString(), 0);
                device.manualEstOffset = Math.max(0, off);
                int lowMv = parseSafe(etBatt.getText().toString(), 2600);
                if (lowMv >= 1800 && lowMv <= 3600) device.lowBattMv = lowMv;
                if (device.totalSprays > 0) device.refillPct = device.computeRefillPct(device.computeHybridTotalSprays());
                save();
                renderStatus();
                renderSchedules();
                toast("Saved (" + device.totalRefillSprays + " sprays)");
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    @Override
    public void onStateChanged(boolean connected, String status) {
        tvDetailStatus.setText((connected ? "● " : "● ") + status);
        btnDetailConnect.setText(connected ? "Disconnect" : "Connect");
        applyConnectionTheme(connected);
    }

    @Override
    public void onResponse(CborCodec.DecodedResponse r) {
        if (r.mT == 157 && r.ack == 200) {
            device.batteryRaw = r.batteryRaw;
            if (!r.firmware.isEmpty()) device.firmware = r.firmware;
            device.currentStatus = r.currentStatus;
            device.currentInterval = r.currentInterval();
            device.sprayNow0 = r.sprayNow0; device.sprayNow10 = r.sprayNow10;
            device.sprayNow20 = r.sprayNow20; device.sprayNow40 = r.sprayNow40;
            device.sched10 = r.sched10; device.sched20 = r.sched20; device.sched40 = r.sched40;
            device.btn10 = r.btn10; device.btn20 = r.btn20; device.btn40 = r.btn40;
            int tot = r.totalSprays();
            if (tot > 0) {
                device.totalSprays = tot;
                device.refillPct = device.computeRefillPct(device.computeHybridTotalSprays());
            }
            device.lastSyncMs = System.currentTimeMillis();
            save();
            renderStatus();
            Alerts.checkBattery(this, device, false);
            toast("Status updated!");
        } else if (r.mT == 164 && r.deviceEpoch > 0) {
            // Device stores local wall-clock time as UTC-shifted epoch (tID = epoch + local offset)
            SimpleDateFormat fmt = new SimpleDateFormat("dd MMM HH:mm:ss", Locale.US);
            fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            lastDeviceClock = fmt.format(new Date(r.deviceEpoch * 1000L));
            renderHeader();
            onLog("Machine clock: " + lastDeviceClock + " (tID=" + r.deviceEpoch + ")");
        } else if (r.mT == 159) {
            if (r.schedules.isEmpty()) {
                toast("Device has no active schedules");
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < r.schedules.size(); i++) {
                    CborCodec.ScheduleBlock b = r.schedules.get(i);
                    int endMin = b.startHour * 60 + b.startMin + b.repeatCount * b.intervalMin;
                    sb.append(String.format(Locale.US, "%d) %02d:%02d–%02d:%02d · %dm · %dx (mask 0x%02X)\n",
                        i + 1, b.startHour, b.startMin, (endMin / 60) % 24, endMin % 60, b.intervalMin, b.repeatCount, b.weekMask));
                }
                new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("Schedules on Device (" + r.schedules.size() + ")")
                    .setMessage(sb.toString().trim())
                    .setPositiveButton("Import", (d, w) -> {
                        device.schedules.clear();
                        for (int i = 0; i < r.schedules.size(); i++) {
                            CborCodec.ScheduleBlock b = r.schedules.get(i);
                            int endMin = b.startHour * 60 + b.startMin + b.repeatCount * b.intervalMin;
                            device.schedules.add(new Models.ScheduleItem(
                                uid(), "Imported " + (i + 1),
                                b.startHour, b.startMin,
                                (endMin / 60) % 24, endMin % 60,
                                b.intervalMin, b.weekMask, true
                            ));
                        }
                        save();
                        renderSchedules();
                        toast("Imported " + r.schedules.size() + " schedule(s)");
                    })
                    .setNegativeButton("Close", null)
                    .show();
            }
        }
    }

    @Override
    public void onLog(String message) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        tvDetailLog.append("[" + ts + "] " + message + "\n");
        svLog.post(() -> svLog.fullScroll(View.FOCUS_DOWN));
    }

    private String formatBatt(int raw) {
        if (raw >= 1000) return String.format(Locale.US, "%.2fV", raw / 1000f);
        if (raw >= 100) return String.format(Locale.US, "%.2fV", raw / 100f);
        return String.valueOf(raw);
    }

    private int parseSafe(String s, int fallback) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return fallback; }
    }

    private String uid() { return UUID.randomUUID().toString(); }

    private String nowStr() {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
