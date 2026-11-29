package com.webaa.extpack;

import java.nio.charset.Charset;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** Push alici suzgeclerinin konu adlari. Webaa'daki "Alicilari secin" ekrani ayni adlari kullanir. */
public final class Seg {
    private Seg() {
    }

    /** Konu adinda gecemeyen her bayt %XX olur (Webaa tarafindaki kodlamayla ayni). */
    public static String enc(String s) {
        if (s == null) return "";
        String v = s.trim();
        if (v.length() > 100) v = v.substring(0, 100);
        StringBuilder o = new StringBuilder();
        for (byte raw : v.getBytes(Charset.forName("UTF-8"))) {
            char c = (char) (raw & 0xff);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '~') {
                o.append(c);
            } else {
                o.append('%').append(Character.toUpperCase(Character.forDigit((raw >> 4) & 15, 16)))
                        .append(Character.toUpperCase(Character.forDigit(raw & 15, 16)));
            }
        }
        return o.toString();
    }

    private static void put(Set<String> out, String prefix, String value) {
        String e = enc(value);
        if (e.length() > 0) out.add(prefix + e);
    }

    /** epochDay: UTC gun sayisi (System.currentTimeMillis() / 86400000). */
    public static Set<String> topics(String lang, String country, int sdk, long versionCode, long epochDay,
                                     boolean notificationsOn, String userId, Collection<String> tags) {
        Set<String> out = new HashSet<String>();
        put(out, "lang_", lang);
        put(out, "country_", country);
        out.add("sdk_" + sdk);
        out.add("app_" + versionCode);
        out.add("wact");
        out.add("wd_" + epochDay);
        out.add("ww_" + (epochDay / 7L));
        if (notificationsOn) out.add("wnotif");
        put(out, "uid_", userId);
        if (tags != null) {
            for (String t : tags) put(out, "tag_", t);
        }
        return out;
    }
}
