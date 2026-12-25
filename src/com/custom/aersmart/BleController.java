package com.custom.aersmart;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@SuppressLint("MissingPermission")
public class BleController {
    public interface Listener {
        void onStateChanged(boolean connected, String status);
        void onResponse(CborCodec.DecodedResponse resp);
        void onLog(String message);
    }

    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<UUID, BluetoothGattCharacteristic> chars = new HashMap<>();
    private BluetoothGatt gatt;
    private boolean ready = false;
    private Runnable onReadyAction = null;

    public BleController(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public boolean isReady() {
        return ready && gatt != null;
    }

    public void connect(String mac, Runnable afterReady) {
        this.onReadyAction = afterReady;
        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        if (bm == null) {
            listener.onLog("Bluetooth service unavailable");
            return;
        }
        BluetoothAdapter adapter = bm.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            listener.onLog("Turn on Bluetooth first");
            listener.onStateChanged(false, "Bluetooth off");
            return;
        }
        if (ready && gatt != null && mac.equalsIgnoreCase(gatt.getDevice().getAddress())) {
            if (afterReady != null) {
                onReadyAction = null;
                afterReady.run();
            }
            return;
        }
        disconnect();
        try {
            BluetoothDevice dev = adapter.getRemoteDevice(mac.toUpperCase());
            listener.onStateChanged(false, "Connecting...");
            listener.onLog("Connecting to " + mac);
            gatt = dev.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
        } catch (IllegalArgumentException e) {
            listener.onLog("Invalid MAC address: " + mac);
            listener.onStateChanged(false, "Invalid MAC");
        }
    }

    public void disconnect() {
        ready = false;
        chars.clear();
        onReadyAction = null;
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (Exception ignored) {}
            gatt = null;
        }
        listener.onStateChanged(false, "Disconnected");
    }

    public boolean write(String uuidStr, byte[] payload, String label) {
        if (gatt == null || !ready) {
            listener.onLog("Not connected (" + label + ")");
            return false;
        }
        BluetoothGattCharacteristic ch = chars.get(UUID.fromString(uuidStr));
        if (ch == null) {
            listener.onLog("Characteristic missing: " + uuidStr);
            return false;
        }
        ch.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        ch.setValue(payload);
        boolean ok = gatt.writeCharacteristic(ch);
        android.util.Log.i("AerBLE", "TX " + label + " ok=" + ok + " hex=" + CborCodec.toHex(payload));
        listener.onLog((ok ? ">> " : "ERR ") + label + " [" + CborCodec.toHex(payload) + "]");
        return ok;
    }

    public void postDelayed(Runnable r, long delayMs) {
        handler.postDelayed(r, delayMs);
    }

    public void clearPending() {
        handler.removeCallbacksAndMessages(null);
    }

    private void handleNotification(byte[] val) {
        if (val == null || val.length == 0) return;
        CborCodec.DecodedResponse resp = CborCodec.decode(val);
        android.util.Log.i("AerBLE", "RX (" + val.length + "B): " + resp.rawHex + " | map=" + resp.debugMap);
        handler.post(() -> {
            listener.onLog("<< mT=" + resp.mT + " mN=" + resp.mN + " ack=" + resp.ack
                + (resp.mT == 157 ? (" batt=" + resp.batteryRaw + " fw=" + resp.firmware + " sprays=" + resp.totalSprays() + " len=" + val.length) : "")
                + (resp.mT == 159 ? (" schedules=" + resp.schedules.size()) : "")
                + (resp.mT == 164 ? (" epoch=" + resp.deviceEpoch) : "")
                + " [" + resp.rawHex + "]");
            listener.onResponse(resp);
        });
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            handler.post(() -> {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    listener.onStateChanged(true, "Connected · discovering...");
                    listener.onLog("Connected (status=" + status + ")");
                    handler.postDelayed(() -> {
                        if (gatt != null) gatt.discoverServices();
                    }, 600);
                } else {
                    ready = false;
                    chars.clear();
                    onReadyAction = null;
                    if (gatt != null) {
                        try { gatt.close(); } catch (Exception ignored) {}
                        gatt = null;
                    }
                    listener.onStateChanged(false, "Disconnected");
                    listener.onLog("Disconnected (status=" + status + ")");
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            handler.post(() -> {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    listener.onLog("Service discovery failed: " + status);
                    return;
                }
                chars.clear();
                for (BluetoothGattService svc : g.getServices()) {
                    for (BluetoothGattCharacteristic ch : svc.getCharacteristics()) {
                        chars.put(ch.getUuid(), ch);
                    }
                }
                // Official app enables local notifications without writing CCCD (6e400001 has no 0x2902)
                BluetoothGattCharacteristic resp = chars.get(UUID.fromString(CborCodec.RESPONSE_UUID));
                if (resp != null) {
                    g.setCharacteristicNotification(resp, true);
                }
                try { g.requestMtu(185); } catch (Exception ignored) {}
                ready = chars.containsKey(UUID.fromString(CborCodec.ACTION_UUID))
                        && chars.containsKey(UUID.fromString(CborCodec.SCHED_UUID));
                if (ready) {
                    listener.onStateChanged(true, "Ready");
                    listener.onLog("Ready (MTU requested, services OK)");
                    Runnable act = onReadyAction;
                    onReadyAction = null;
                    if (act != null) handler.postDelayed(act, 650);
                } else {
                    listener.onLog("Smart Matic UUIDs not found on device");
                    listener.onStateChanged(false, "Wrong device");
                }
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            android.util.Log.i("AerBLE", "MTU changed: " + mtu + " status=" + status);
            handler.post(() -> listener.onLog("MTU=" + mtu + " (status=" + status + ")"));
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
            handleNotification(ch.getValue());
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch, byte[] value) {
            handleNotification(value);
        }
    };
}
