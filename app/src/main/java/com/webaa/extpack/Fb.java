package com.webaa.extpack;

import android.content.Context;
import android.os.Bundle;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.installations.FirebaseInstallations;
import java.util.Iterator;
import org.json.JSONObject;

/** Firebase Analytics ve kurulum kimligi (Console'da uygulama ici mesaji bu kimlikle bir cihazda denersin). */
public final class Fb {
    private Fb() {
    }

    /** PushBoot, Firebase baslatildiktan sonra ve yalnizca uygulamada Analytics acikken cagirir. */
    public static void start(final Context c) {
        try {
            FirebaseAnalytics.getInstance(c);
        } catch (Throwable ignored) {
        }
        try {
            FirebaseInstallations.getInstance().getId().addOnSuccessListener(new OnSuccessListener<String>() {
                @Override
                public void onSuccess(String id) {
                    if (id != null) c.getSharedPreferences("webaa_push", Context.MODE_PRIVATE).edit().putString("fid", id).apply();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** params: {"ad": "deger", "adet": 2} biciminde JSON; bos olabilir. */
    static void log(Context c, String name, String params) {
        try {
            if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]{0,39}")) return;
            Bundle b = new Bundle();
            if (params != null && params.startsWith("{")) {
                JSONObject j = new JSONObject(params);
                Iterator<String> keys = j.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    Object v = j.get(k);
                    if (v instanceof Integer || v instanceof Long) b.putLong(k, ((Number) v).longValue());
                    else if (v instanceof Number) b.putDouble(k, ((Number) v).doubleValue());
                    else b.putString(k, String.valueOf(v));
                }
            }
            FirebaseAnalytics.getInstance(c).logEvent(name, b);
        } catch (Throwable ignored) {
        }
    }
}
