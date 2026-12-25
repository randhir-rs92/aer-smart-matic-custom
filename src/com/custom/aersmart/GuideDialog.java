package com.custom.aersmart;

import android.app.AlertDialog;
import android.content.Context;
import android.text.Html;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Built-in user guide dialog explaining Aer Custom features, connection states, and hardware notes.
 */
public final class GuideDialog {
    private GuideDialog() {}

    public static void show(Context ctx) {
        String html = ""
            + "<h3>1. Getting Started</h3>"
            + "<p>• Close or force-stop the <b>official Godrej app</b> first so it releases the Bluetooth link.<br>"
            + "• Tap <b>+ Add</b> to scan for nearby Smart Matic machines (or enter a MAC address manually).<br>"
            + "• Give each machine a custom <b>name</b>, <b>color tag</b>, <b>refill capacity</b> (default 2200), and <b>low-battery alert</b> (default 2600 mV).</p>"

            + "<h3>2. Connection Color Theme</h3>"
            + "<p>• <b>Yellow / Amber:</b> Disconnected (cached values shown).<br>"
            + "• <b>Green:</b> Connected &amp; ready. Opening a machine auto-fetches live status and clock.</p>"

            + "<h3>3. Multiple Custom Schedules</h3>"
            + "<p>• Open a machine → <b>Schedules</b> tab → tap <b>+ Custom</b> or <b>Presets</b>.<br>"
            + "• Set any interval from <b>1 to 255 minutes</b>, start/end times (supports overnight &amp; 24-hour schedules), and days of the week.<br>"
            + "• Toggle individual schedules ON/OFF, then tap <b>Push Active Schedules to Device</b>.<br>"
            + "• The machine executes schedules natively — your phone doesn't need to stay connected.<br>"
            + "• Use <b>Read</b> to inspect schedules stored on the machine (and import them), or <b>Pause / Resume / Clear All</b>.</p>"

            + "<h3>4. Refill Capacity &amp; Hybrid Tracker</h3>"
            + "<p>• Official presets (<b>10m / 20m / 40m</b>), <b>Spray Now</b>, and button presses are counted directly by the machine.<br>"
            + "• On firmware <b>3.0.6-T1</b>, custom-interval scheduled sprays (like 15m, 60m, 90m) execute normally but are <b>not</b> added to the machine's onboard <i>sc[]</i> counter.<br>"
            + "• Aer Custom estimates those custom-interval sprays since your last <b>Reset Refill</b> and combines them with the machine counter (plus an optional manual offset in <b>Edit Machine</b>).<br>"
            + "• When you insert a new refill (e.g., 2000 or 2200 sprays), set its capacity in <b>Edit Machine</b> and tap <b>Reset Refill</b>.</p>"

            + "<h3>5. Auto-Sync &amp; Battery Alerts</h3>"
            + "<p>• Tap the <b>AUTO-SYNC</b> card on the home screen to enable/disable background sync and customize the <b>interval (1–168h)</b> and <b>preferred start time</b>.<br>"
            + "• Runs silently in the background when your phone is within BLE range.<br>"
            + "• Battery color: <b>Normal</b> (≥ threshold), <b>Yellow Low</b> (&lt; threshold), <b>Red Critical</b> (&lt; 2.40V). A push notification fires at most once per 24h per machine.</p>"

            + "<h3>6. Utilities &amp; Good to Know</h3>"
            + "<p>• <b>Sync Clock</b> updates the machine's internal clock to your phone's timezone.<br>"
            + "• <b>Rename / Edit</b> lets you update name, refill capacity, manual offset, and low-battery threshold.<br>"
            + "• Very short intervals (&lt; 5 min) empty a refill quickly — a warning prompt protects you from accidental pushes.<br>"
            + "• The factory <i>testLed</i> command (<i>mT: 113</i>) is intentionally omitted because it latches the LEDs ON continuously on firmware <b>3.0.6-T1</b> with no turn-off command.<br>"
            + "• For official firmware OTA updates, use the official Godrej app.</p>";

        ScrollView sv = new ScrollView(ctx);
        int pad = Math.round(18 * ctx.getResources().getDisplayMetrics().density);
        TextView tv = new TextView(ctx);
        tv.setPadding(pad, pad / 2, pad, pad / 2);
        tv.setText(Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT));
        tv.setTextColor(0xFFDCE5EE);
        tv.setTextSize(13.5f);
        tv.setLineSpacing(4f, 1.15f);
        sv.addView(tv);

        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Aer Custom Guide")
            .setView(sv)
            .setPositiveButton("Got it", null)
            .show();
    }
}
