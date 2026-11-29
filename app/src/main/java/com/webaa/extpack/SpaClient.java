package com.webaa.extpack;

import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

/**
 * Uygulama dosyalarini https://appassets.androidplatform.net/ adresinden sunar; History API yollari index.html'e duser.
 * Telefonda uretilen uygulamanin kendi istemcisi (yalnizca onPageFinished ve shouldOverrideUrlLoading) korunur.
 */
final class SpaClient extends WebViewClient {
    private final WebViewClient inner;
    private final AssetManager assets;
    private boolean cleared = false;

    SpaClient(WebViewClient inner, AssetManager assets) {
        this.inner = inner;
        this.assets = assets;
    }

    private InputStream open(String name) {
        try {
            return assets.open(name);
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri u = request != null ? request.getUrl() : null;
        if (u == null || !SpaPath.HOST.equals(u.getHost())) return null;
        String name = SpaPath.asset(u.getPath());
        InputStream in = name != null ? open(name) : null;
        if (in == null && name != null && SpaPath.isRoute(name)) {
            name = "index.html";
            in = open(name);
        }
        if (in == null) return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        String ext = SpaPath.extension(name);
        String mime = SpaPath.mime(ext);
        if (mime == null) mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime == null) mime = "application/octet-stream";
        return new WebResourceResponse(mime, SpaPath.isText(mime) ? "utf-8" : null, in);
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        // uygulamanin kendi adresi "harici baglanti" sayilip tarayiciya gonderilmez
        Uri u = request != null ? request.getUrl() : null;
        if (u != null && SpaPath.HOST.equals(u.getHost())) return false;
        return inner.shouldOverrideUrlLoading(view, request);
    }

    @Override
    public void onPageFinished(WebView view, String url) {
        if (!cleared && url != null && url.startsWith(SpaPath.BASE) && !url.contains("w2a_splash.html")) {
            cleared = true;
            view.clearHistory();   // geri tusu acilis ekranina donmesin
        }
        inner.onPageFinished(view, url);
    }
}
