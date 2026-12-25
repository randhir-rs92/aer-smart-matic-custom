package com.custom.aersmart;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class DeviceStore {
    private static final String PREFS = "aer_custom_store_v2";
    private static final String KEY_DEVICES = "devices";

    private DeviceStore() {}

    public static List<Models.DeviceItem> load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_DEVICES, null);
        List<Models.DeviceItem> list = new ArrayList<>();
        if (raw == null) {
            return list;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) list.add(Models.DeviceItem.fromJson(o));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public static void save(Context ctx, List<Models.DeviceItem> list) {
        JSONArray arr = new JSONArray();
        for (Models.DeviceItem d : list) arr.put(d.toJson());
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEVICES, arr.toString())
            .apply();
    }

    public static Models.DeviceItem findById(Context ctx, String id) {
        for (Models.DeviceItem d : load(ctx)) {
            if (d.id.equals(id)) return d;
        }
        return null;
    }

    public static void upsert(Context ctx, Models.DeviceItem item) {
        List<Models.DeviceItem> list = load(ctx);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(item.id)) {
                list.set(i, item);
                save(ctx, list);
                return;
            }
        }
        list.add(item);
        save(ctx, list);
    }

    public static void deleteById(Context ctx, String id) {
        List<Models.DeviceItem> list = load(ctx);
        list.removeIf(d -> d.id.equals(id));
        save(ctx, list);
    }
}
