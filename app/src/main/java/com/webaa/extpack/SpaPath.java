package com.webaa.extpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tek sayfa yonlendirmesi: sanal adresteki yolun hangi uygulama dosyasina karsilik geldigi. Android sinifi kullanmaz. */
final class SpaPath {
    static final String HOST = "appassets.androidplatform.net";
    static final String BASE = "https://" + HOST + "/";

    private SpaPath() {
    }

    /** Cozulmus (decode edilmis) yoldan assets icindeki dosya adi; gecersizse null. */
    static String asset(String path) {
        String p = path == null ? "" : path;
        if (p.indexOf('\\') >= 0 || p.indexOf('\0') >= 0) return null;
        List<String> parts = new ArrayList<String>();
        for (String s : p.split("/")) {
            if (s.length() == 0 || s.equals(".")) continue;
            if (s.equals("..")) return null;
            parts.add(s);
        }
        StringBuilder b = new StringBuilder();
        for (String s : parts) {
            if (b.length() > 0) b.append('/');
            b.append(s);
        }
        if (b.length() == 0) return "index.html";
        if (p.endsWith("/")) b.append("/index.html");
        return b.toString();
    }

    /** Son parcasinda nokta olmayan yol uygulama ici bir sayfadir (React/Vue router): dosya yoksa index.html verilir. */
    static boolean isRoute(String asset) {
        return asset.substring(asset.lastIndexOf('/') + 1).indexOf('.') < 0;
    }

    static String extension(String asset) {
        String name = asset.substring(asset.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Android'in tur tablosuna birakilamayacak uzantilar; digerleri icin null. */
    static String mime(String ext) {
        if (ext.equals("html") || ext.equals("htm")) return "text/html";
        if (ext.equals("js") || ext.equals("mjs")) return "application/javascript";
        if (ext.equals("css")) return "text/css";
        if (ext.equals("json") || ext.equals("map")) return "application/json";
        if (ext.equals("svg")) return "image/svg+xml";
        if (ext.equals("wasm")) return "application/wasm";
        if (ext.equals("webmanifest")) return "application/manifest+json";
        return null;
    }

    static boolean isText(String mime) {
        return mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("xml");
    }
}
