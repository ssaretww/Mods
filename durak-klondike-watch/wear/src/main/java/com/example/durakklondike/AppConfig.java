package com.example.durakklondike;

import android.content.Context;
import android.content.SharedPreferences;

public final class AppConfig {
    // Самый популярный сайт Дурак Онлайн (веб-версия R-Soft / RSTGames)
    public static final String DEFAULT_SITE_URL = "https://durak.rstgames.com/play/";

    public static final String PATH_AUTH_REQUEST = "/auth/request";
    public static final String PATH_AUTH_SESSION = "/auth/session";
    public static final String REMOTE_AUTH_URI   = "durakwatch://auth?source=watch";

    private static final String PREFS = "durak_config_prefs";
    private static final String KEY_CUSTOM_URL = "custom_site_url";

    private AppConfig() {}

    public static String getSiteUrl(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = sp.getString(KEY_CUSTOM_URL, null);
        if (saved != null && !saved.trim().isEmpty()) {
            return normalizeUrl(saved);
        }
        return DEFAULT_SITE_URL;
    }

    public static void setCustomSiteUrl(Context ctx, String url) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM_URL, normalizeUrl(url))
                .apply();
    }

    public static boolean isPlaceholderUrl(String url) {
        return url == null || url.contains("[УКАЖИ_URL_САЙТА]") || url.trim().isEmpty();
    }

    public static String normalizeUrl(String raw) {
        String u = raw.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        return u;
    }
}
