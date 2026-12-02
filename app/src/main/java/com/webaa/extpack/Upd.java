package com.webaa.extpack;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import org.json.JSONObject;

/**
 * Uzaktan guncelleme duyurusu. Sahibinin GitHub Pages'te yayinladigi kucuk surum.json dosyasini okur:
 *   latest {code, name} : en yeni surum; kodu bu uygulamanin surum kodundan buyukse "Yeni surum var" penceresi (Sonra ile kapanir)
 *   min                 : en dusuk desteklenen surum kodu; bunun altindaysa kapatilamayan "Devam etmek icin guncelle" ekrani
 *   notice {id, kind, title, text} : duyuru ya da bakim mesaji; ayni kimlik bir kez gosterilir
 * Dosya acilista okunur (en fazla 16 KB, yalniz https). Internet yoksa ya da dosya bozuksa hicbir sey gosterilmez.
 */
public final class Upd {
    private static final String PREFS = "webaa_upd";
    private static final long RECHECK_MS = 6L * 3600L * 1000L;
    private static final long RETRY_MS = 60L * 1000L;
    private static final int MAX_BYTES = 16 * 1024;

    private static volatile boolean fetching = false;
    private static long fetchedAt = 0L;
    private static long triedAt = 0L;
    private static JSONObject data = null;
    private static boolean updShown = false;
    private static String noticeShown = "";
    private static AlertDialog dialog = null;
    private static Activity owner = null;
    private static WeakReference<Activity> cur = null;
    private static boolean leaving = false;

    private Upd() {
    }

    private static String s(String tr, String en) {
        return "tr".equals(Locale.getDefault().getLanguage()) ? tr : en;
    }

    private static String clip(String t, int max) {
        if (t == null) return "";
        t = t.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** Ana ekran one gelince (ana is parcaciginda) cagrilir. */
    static void check(Activity a, String url) {
        try {
            if (a == null || a.isFinishing()) return;
            cur = new WeakReference<Activity>(a);
            if (data != null) present(a);
            long now = System.currentTimeMillis();
            boolean stale = fetchedAt == 0L || now - fetchedAt > RECHECK_MS;
            if (stale && !fetching && now - triedAt > RETRY_MS) fetch(url, now);
        } catch (Throwable ignored) {
        }
    }

    private static void fetch(final String url, long now) {
        if (url == null || !url.regionMatches(true, 0, "https://", 0, 8)) return;
        fetching = true;
        triedAt = now;
        new Thread() {
            @Override
            public void run() {
                JSONObject j = null;
                try {
                    String raw = get(url);
                    if (raw != null) j = new JSONObject(raw);
                } catch (Throwable ignored) {
                }
                final JSONObject res = j;
                fetching = false;
                if (res == null) return;
                Activity f = cur == null ? null : cur.get();
                if (f == null) return;
                f.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            data = res;
                            fetchedAt = System.currentTimeMillis();
                            Activity g = cur == null ? null : cur.get();
                            if (g != null) present(g);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }.start();
    }

    private static String get(String u) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(5000);
            con.setReadTimeout(5000);
            con.setUseCaches(false);
            if (con.getResponseCode() != 200) return null;
            InputStream in = con.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > MAX_BYTES) return null;
            }
            in.close();
            return bo.toString("UTF-8");
        } catch (Throwable e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static long versionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : (long) pi.versionCode;
        } catch (Throwable e) {
            return 0L;
        }
    }

    /** Okunan dosyaya gore gosterilecek pencereyi secer: zorunlu guncelleme, yeni surum, sonra duyuru. */
    private static void present(Activity a) {
        try {
            if (data == null || a == null || a.isFinishing() || dialog != null) return;
            String pkg = data.optString("pkg", "");
            if (pkg.length() > 0 && !pkg.equals(a.getPackageName())) return;
            long vc = versionCode(a);
            long min = data.optLong("min", 0L);
            JSONObject latest = data.optJSONObject("latest");
            long lc = latest == null ? 0L : latest.optLong("code", 0L);
            if (min > 0L && vc > 0L && vc < min) {
                showUpdate(a, true, latest);
                return;
            }
            if (lc > vc && vc > 0L && !updShown) {
                updShown = true;
                showUpdate(a, false, latest);
                return;
            }
            showNotice(a, data.optJSONObject("notice"));
        } catch (Throwable ignored) {
        }
    }

    private static void showUpdate(final Activity a, boolean force, JSONObject latest) {
        String name = latest == null ? "" : clip(latest.optString("name", ""), 30);
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        if (force) {
            b.setTitle(s("Devam etmek için güncelle", "Update required"));
            b.setMessage(s("Bu sürüm artık desteklenmiyor. Uygulamayı kullanmaya devam etmek için lütfen güncelle.",
                    "This version is no longer supported. Please update to keep using the app."));
            b.setCancelable(false);
            b.setPositiveButton(s("Güncelle", "Update"), null);
        } else {
            b.setTitle(s("Yeni sürüm var", "New version available"));
            b.setMessage(s("Uygulamanın yeni bir sürümü yayında", "A new version of the app is available")
                    + (name.length() > 0 ? " (" + name + ")" : "") + ".");
            b.setPositiveButton(s("Güncelle", "Update"), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    leaving = true;
                    openStore(a);
                }
            });
            b.setNegativeButton(s("Sonra", "Later"), null);
            b.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface d) {
                    dialog = null;
                    owner = null;
                    if (leaving) {
                        leaving = false;
                        return;
                    }
                    present(a);
                }
            });
        }
        close(null);
        AlertDialog d = b.create();
        d.setCanceledOnTouchOutside(!force);
        d.show();
        dialog = d;
        owner = a;
        if (force) {
            // Guncelle pencereyi kapatmaz: kullanici Play'den donunce ekran hala orada olur
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openStore(a);
                }
            });
        }
    }

    private static void showNotice(Activity a, JSONObject n) {
        if (n == null) return;
        String text = clip(n.optString("text", ""), 300);
        if (text.length() == 0) return;
        String id = n.optString("id", "");
        String key = id.length() > 0 ? id : "t" + text.hashCode();
        if (key.equals(noticeShown)) return;
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (key.equals(sp.getString("seen", ""))) {
            noticeShown = key;
            return;
        }
        String title = clip(n.optString("title", ""), 60);
        if (title.length() == 0) title = "maint".equals(n.optString("kind", "")) ? s("Bakım", "Maintenance") : s("Duyuru", "Announcement");
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setTitle(title);
        b.setMessage(text);
        b.setPositiveButton(s("Tamam", "OK"), null);
        b.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                dialog = null;
                owner = null;
            }
        });
        close(null);
        dialog = b.show();
        owner = a;
        noticeShown = key;
        sp.edit().putString("seen", key).apply();
    }

    private static void openStore(Activity a) {
        String p = a.getPackageName();
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + p)));
            return;
        } catch (Throwable ignored) {
        }
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + p)));
        } catch (Throwable ignored) {
            // Play ya da tarayici yoksa pencere acik kalir
        }
    }

    /** Pencereyi kapatir; a verilirse yalnizca o ekrana aitse. */
    static void close(Activity a) {
        try {
            if (a != null && a != owner) return;
            AlertDialog d = dialog;
            dialog = null;
            owner = null;
            if (d != null) {
                leaving = true;
                d.dismiss();
                leaving = false;
            }
        } catch (Throwable ignored) {
        }
    }
}
