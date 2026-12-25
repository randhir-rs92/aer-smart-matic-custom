package com.custom.aersmart;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 42;
    private LinearLayout llDevices;
    private TextView tvEmpty, tvDeviceCount, tvAutoSyncSummary;
    private List<Models.DeviceItem> devices = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private BleController quickBle;
    private boolean scanning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        llDevices = findViewById(R.id.llDevices);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvDeviceCount = findViewById(R.id.tvDeviceCount);
        tvAutoSyncSummary = findViewById(R.id.tvAutoSyncSummary);

        findViewById(R.id.cardAutoSync).setOnClickListener(v -> showAutoSyncDialog());
        updateAutoSyncSummary();

        quickBle = new BleController(this, new BleController.Listener() {
            @Override public void onStateChanged(boolean connected, String status) {}
            @Override public void onResponse(CborCodec.DecodedResponse resp) {}
            @Override public void onLog(String message) {}
        });

        findViewById(R.id.btnGuide).setOnClickListener(v -> GuideDialog.show(this));
        findViewById(R.id.btnAddDevice).setOnClickListener(v -> showAddChooser());
        Alerts.ensureChannel(this);
        DailySyncJobService.scheduleIfNeeded(this);
        ensurePermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDevices();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        quickBle.disconnect();
    }

    private void updateAutoSyncSummary() {
        SyncPrefs sp = SyncPrefs.load(this);
        tvAutoSyncSummary.setText(sp.summary());
        tvAutoSyncSummary.setTextColor(getColor(sp.enabled ? R.color.accent : R.color.text_secondary));
    }

    private void showAutoSyncDialog() {
        SyncPrefs cur = SyncPrefs.load(this);
        final int[] pHour = {cur.prefHour};
        final int[] pMin = {cur.prefMin};

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(6));

        Switch swEnabled = new Switch(this);
        swEnabled.setText("Enable background auto-sync");
        swEnabled.setTextColor(getColor(R.color.text_primary));
        swEnabled.setChecked(cur.enabled);
        root.addView(swEnabled);

        TextView lblIv = new TextView(this);
        lblIv.setText("Sync interval (hours, 1–168)");
        lblIv.setTextColor(getColor(R.color.text_secondary));
        lblIv.setTextSize(12);
        lblIv.setPadding(0, dp(12), 0, dp(4));
        root.addView(lblIv);

        EditText etIv = new EditText(this);
        etIv.setText(String.valueOf(cur.intervalHours));
        etIv.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etIv.setTextColor(getColor(R.color.accent));
        etIv.setBackgroundResource(R.drawable.bg_input);
        etIv.setPadding(dp(12), dp(8), dp(12), dp(8));
        etIv.setSingleLine(true);
        root.addView(etIv);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setPadding(0, dp(8), 0, 0);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int h : new int[]{1, 2, 4, 6, 12, 24, 48}) {
            TextView tv = new TextView(this);
            tv.setText(h + "h");
            tv.setTextSize(12);
            tv.setTextColor(getColor(R.color.text_secondary));
            tv.setBackgroundResource(R.drawable.bg_chip);
            tv.setPadding(dp(11), dp(6), dp(11), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(5), 0);
            tv.setLayoutParams(lp);
            tv.setOnClickListener(v -> etIv.setText(String.valueOf(h)));
            chips.addView(tv);
        }
        hsv.addView(chips);
        root.addView(hsv);

        CheckBox cbUseTime = new CheckBox(this);
        cbUseTime.setText("Only start syncing from preferred time");
        cbUseTime.setTextColor(getColor(R.color.text_secondary));
        cbUseTime.setChecked(cur.usePreferredTime);
        cbUseTime.setPadding(0, dp(10), 0, 0);
        root.addView(cbUseTime);

        Button btnTime = new Button(this);
        btnTime.setBackgroundResource(R.drawable.bg_input);
        btnTime.setTextColor(getColor(R.color.text_primary));
        btnTime.setText(String.format(Locale.US, "Preferred time: %02d:%02d", pHour[0], pMin[0]));
        btnTime.setAllCaps(false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        tlp.setMargins(0, dp(6), 0, 0);
        btnTime.setLayoutParams(tlp);
        btnTime.setOnClickListener(v -> new TimePickerDialog(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK, (tp, hh, mm) -> {
            pHour[0] = hh; pMin[0] = mm;
            btnTime.setText(String.format(Locale.US, "Preferred time: %02d:%02d", hh, mm));
        }, pHour[0], pMin[0], true).show());
        root.addView(btnTime);

        TextView note = new TextView(this);
        note.setText("Runs silently when your phone is within BLE range. LED blink is skipped during background syncs.");
        note.setTextColor(getColor(R.color.text_secondary));
        note.setTextSize(11);
        note.setPadding(0, dp(8), 0, 0);
        root.addView(note);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Auto-Sync Settings")
            .setView(root)
            .setPositiveButton("Save", (d, w) -> {
                int iv = cur.intervalHours;
                try {
                    int parsed = Integer.parseInt(etIv.getText().toString().trim());
                    if (parsed >= 1 && parsed <= 168) iv = parsed;
                    else toast("Interval clamped to 1–168 hours");
                } catch (Exception ignored) {}
                SyncPrefs updated = new SyncPrefs(swEnabled.isChecked(), iv, pHour[0], pMin[0], cbUseTime.isChecked());
                SyncPrefs.save(this, updated);
                DailySyncJobService.reschedule(this);
                updateAutoSyncSummary();
                toast("Auto-sync: " + updated.summary());
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void refreshDevices() {
        devices = DeviceStore.load(this);
        llDevices.removeAllViews();
        tvEmpty.setVisibility(devices.isEmpty() ? View.VISIBLE : View.GONE);
        tvDeviceCount.setText(devices.size() == 1 ? "1 saved machine" : devices.size() + " saved machines");

        LayoutInflater inf = LayoutInflater.from(this);
        for (Models.DeviceItem d : devices) {
            View card = inf.inflate(R.layout.item_device, llDevices, false);
            View dot = card.findViewById(R.id.viewColorDot);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(Models.COLOR_VALUES[d.colorIndex]);
            gd.setCornerRadius(dp(6));
            dot.setBackground(gd);

            ((TextView) card.findViewById(R.id.tvDevName)).setText(d.name);
            ((TextView) card.findViewById(R.id.tvDevMac)).setText(d.mac);

            StringBuilder meta = new StringBuilder();
            meta.append(d.activeScheduleCount()).append(" active");
            int hybrid = d.computeHybridTotalSprays();
            if (d.refillPct >= 0 || hybrid > 0) meta.append(" · Refill ").append(d.computeRefillPct(hybrid)).append("%");
            int mv = Alerts.toMillivolts(d.batteryRaw);
            if (mv > 0) {
                meta.append(" · ").append(Alerts.formatBattery(d.batteryRaw));
                if (mv < d.lowBattMv) meta.append(" ⚠");
            }
            TextView tvMeta = card.findViewById(R.id.tvDevMeta);
            tvMeta.setText(meta.toString());
            if (mv > 0 && mv < 2400) tvMeta.setTextColor(0xFFEF5350);
            else if (mv > 0 && mv < d.lowBattMv) tvMeta.setTextColor(0xFFFBBF24);
            else tvMeta.setTextColor(getColor(R.color.accent));

            card.setOnClickListener(v -> {
                quickBle.disconnect();
                Intent i = new Intent(this, DeviceDetailActivity.class);
                i.putExtra("device_id", d.id);
                startActivity(i);
            });

            card.findViewById(R.id.btnQuickSpray).setOnClickListener(v -> {
                if (!ensurePermissions()) return;
                toast("Spraying " + d.name + "...");
                quickBle.connect(d.mac, () -> {
                    quickBle.write(CborCodec.ACTION_UUID, CborCodec.encodeSprayNow(154, 0), "quickSpray");
                    quickBle.postDelayed(() -> quickBle.disconnect(), 1800);
                });
            });

            card.findViewById(R.id.btnDevMenu).setOnClickListener(v -> showDeviceMenu(d));
            llDevices.addView(card);
        }
    }

    private String formatBatt(int raw) {
        if (raw >= 1000) return String.format(Locale.US, "%.2fV", raw / 1000f);
        if (raw >= 100) return String.format(Locale.US, "%.2fV", raw / 100f);
        return String.valueOf(raw);
    }

    private void showDeviceMenu(Models.DeviceItem d) {
        String[] opts = {"Edit Name & Color", "Delete Machine"};
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(d.name)
            .setItems(opts, (dlg, which) -> {
                if (which == 0) showDeviceEditorDialog(d, null);
                else confirmDelete(d);
            })
            .show();
    }

    private void confirmDelete(Models.DeviceItem d) {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Delete \"" + d.name + "\"?")
            .setMessage("Removes this machine and its saved schedules from Aer Custom. The official app is unaffected.")
            .setPositiveButton("Delete", (dlg, w) -> {
                DeviceStore.deleteById(this, d.id);
                refreshDevices();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showAddChooser() {
        String[] opts = {"Scan Nearby Smart Matic", "Enter MAC Address Manually"};
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Add Machine")
            .setItems(opts, (dlg, which) -> {
                if (which == 0) {
                    if (ensurePermissions()) startScanDialog();
                } else {
                    showDeviceEditorDialog(null, "");
                }
            })
            .show();
    }

    private void showDeviceEditorDialog(Models.DeviceItem existing, String prefillMac) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(6));

        TextView lblName = new TextView(this);
        lblName.setText("Machine Name (e.g. Living Room, Bathroom)");
        lblName.setTextColor(getColor(R.color.text_secondary));
        lblName.setTextSize(12);
        root.addView(lblName);

        EditText etName = new EditText(this);
        etName.setText(existing != null ? existing.name : "");
        etName.setHint("Living Room");
        etName.setTextColor(getColor(R.color.text_primary));
        etName.setHintTextColor(getColor(R.color.text_secondary));
        root.addView(etName);

        TextView lblMac = new TextView(this);
        lblMac.setText("Bluetooth MAC Address");
        lblMac.setTextColor(getColor(R.color.text_secondary));
        lblMac.setTextSize(12);
        lblMac.setPadding(0, dp(10), 0, 0);
        root.addView(lblMac);

        EditText etMac = new EditText(this);
        etMac.setText(existing != null ? existing.mac : (prefillMac != null ? prefillMac : ""));
        etMac.setHint("A4:C1:38:XX:XX:XX");
        etMac.setTextColor(getColor(R.color.text_primary));
        etMac.setHintTextColor(getColor(R.color.text_secondary));
        etMac.setSingleLine(true);
        root.addView(etMac);

        TextView lblCap = new TextView(this);
        lblCap.setText("Refill Capacity (sprays, default 2200)");
        lblCap.setTextColor(getColor(R.color.text_secondary));
        lblCap.setTextSize(12);
        lblCap.setPadding(0, dp(10), 0, 0);
        root.addView(lblCap);

        EditText etCap = new EditText(this);
        etCap.setText(String.valueOf(existing != null ? existing.totalRefillSprays : 2200));
        etCap.setHint("2200");
        etCap.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etCap.setTextColor(getColor(R.color.text_primary));
        etCap.setHintTextColor(getColor(R.color.text_secondary));
        etCap.setSingleLine(true);
        root.addView(etCap);

        TextView lblBatt = new TextView(this);
        lblBatt.setText("Low Battery Alert (mV, default 2600 = 2.60V)");
        lblBatt.setTextColor(getColor(R.color.text_secondary));
        lblBatt.setTextSize(12);
        lblBatt.setPadding(0, dp(10), 0, 0);
        root.addView(lblBatt);

        EditText etBatt = new EditText(this);
        etBatt.setText(String.valueOf(existing != null ? existing.lowBattMv : 2600));
        etBatt.setHint("2600");
        etBatt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etBatt.setTextColor(getColor(R.color.text_primary));
        etBatt.setHintTextColor(getColor(R.color.text_secondary));
        etBatt.setSingleLine(true);
        root.addView(etBatt);

        TextView lblColor = new TextView(this);
        lblColor.setText("Color Tag");
        lblColor.setTextColor(getColor(R.color.text_secondary));
        lblColor.setTextSize(12);
        lblColor.setPadding(0, dp(12), 0, dp(6));
        root.addView(lblColor);

        final int[] chosenColor = {existing != null ? existing.colorIndex : (devices.size() % Models.COLOR_VALUES.length)};
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        List<TextView> swatches = new ArrayList<>();
        for (int i = 0; i < Models.COLOR_VALUES.length; i++) {
            final int ci = i;
            TextView sw = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            sw.setLayoutParams(lp);
            sw.setGravity(Gravity.CENTER);
            sw.setTextColor(0xFF0F1720);
            sw.setTextSize(14);
            sw.setOnClickListener(v -> {
                chosenColor[0] = ci;
                updateSwatches(swatches, chosenColor[0]);
            });
            swatches.add(sw);
            colorRow.addView(sw);
        }
        updateSwatches(swatches, chosenColor[0]);
        root.addView(colorRow);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(existing != null ? "Edit Machine" : "Add Machine")
            .setView(root)
            .setPositiveButton("Save", (dlg, w) -> {
                String name = etName.getText().toString().trim();
                String mac = etMac.getText().toString().trim().toUpperCase(Locale.US);
                if (name.isEmpty()) name = "Smart Matic";
                if (!mac.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")) {
                    toast("Invalid MAC format (use AA:BB:CC:DD:EE:FF)");
                    return;
                }
                int cap = 2200;
                try {
                    int parsed = Integer.parseInt(etCap.getText().toString().trim());
                    if (parsed >= 1) cap = parsed;
                } catch (Exception ignored) {}
                int lowMv = 2600;
                try {
                    int parsedMv = Integer.parseInt(etBatt.getText().toString().trim());
                    if (parsedMv >= 1800 && parsedMv <= 3600) lowMv = parsedMv;
                } catch (Exception ignored) {}
                if (existing != null) {
                    existing.name = name;
                    existing.mac = mac;
                    existing.colorIndex = chosenColor[0];
                    existing.totalRefillSprays = cap;
                    existing.lowBattMv = lowMv;
                    if (existing.totalSprays > 0) existing.refillPct = existing.computeRefillPct(existing.computeHybridTotalSprays());
                    DeviceStore.upsert(this, existing);
                } else {
                    Models.DeviceItem item = new Models.DeviceItem(
                        UUID.randomUUID().toString(), name, mac, chosenColor[0]);
                    item.totalRefillSprays = cap;
                    item.lowBattMv = lowMv;
                    item.refillStartMs = System.currentTimeMillis();
                    DeviceStore.upsert(this, item);
                }
                refreshDevices();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void updateSwatches(List<TextView> swatches, int selected) {
        for (int i = 0; i < swatches.size(); i++) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(Models.COLOR_VALUES[i]);
            gd.setCornerRadius(dp(8));
            if (i == selected) gd.setStroke(dp(2), 0xFFFFFFFF);
            swatches.get(i).setBackground(gd);
            swatches.get(i).setText(i == selected ? "✓" : "");
        }
    }

    private void startScanDialog() {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            toast("Enable Bluetooth first");
            return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            toast("BLE scanner unavailable");
            return;
        }
        Map<String, Integer> foundRssi = new LinkedHashMap<>();
        Map<String, String> foundNames = new LinkedHashMap<>();
        AlertDialog dlg = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Scanning for Smart Matic...")
            .setMessage("Looking for nearby dispensers (5s)...")
            .setNegativeButton("Cancel", null)
            .create();
        dlg.show();

        ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                String name = result.getDevice().getName();
                if (name == null && result.getScanRecord() != null) name = result.getScanRecord().getDeviceName();
                if (name != null && (name.toLowerCase(Locale.US).contains("matic") || name.toLowerCase(Locale.US).contains("aer"))) {
                    String addr = result.getDevice().getAddress();
                    foundRssi.put(addr, result.getRssi());
                    foundNames.put(addr, name);
                }
            }
        };
        scanning = true;
        scanner.startScan(cb);
        handler.postDelayed(() -> {
            if (scanning) {
                scanning = false;
                try { scanner.stopScan(cb); } catch (Exception ignored) {}
            }
            if (!dlg.isShowing()) return;
            dlg.dismiss();
            if (foundRssi.isEmpty()) {
                toast("No Smart Matic found (close Godrej app?)");
                return;
            }
            List<String> addrs = new ArrayList<>(foundRssi.keySet());
            addrs.sort((a, b) -> Integer.compare(foundRssi.get(b), foundRssi.get(a)));
            String[] labels = new String[addrs.size()];
            for (int i = 0; i < addrs.size(); i++) {
                String a = addrs.get(i);
                labels[i] = foundNames.get(a) + " (" + foundRssi.get(a) + " dBm)\n" + a;
            }
            new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Found Smart Matic Devices")
                .setItems(labels, (d, which) -> showDeviceEditorDialog(null, addrs.get(which)))
                .show();
        }, 5000);
    }

    private boolean ensurePermissions() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
            return false;
        }
        return true;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
