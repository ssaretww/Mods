package com.example.durakklondike;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;

import org.json.JSONObject;

/**
 * Хранилище сессии авторизации (cookies, localStorage, токен) на часах.
 */
public final class SessionStore {
    private static final String PREFS = "durak_watch_session";
    private static final String KEY_COOKIES = "cookies";
    private static final String KEY_LOCAL_STORAGE = "local_storage";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_URL = "final_url";
    private static final String KEY_UPDATED_AT = "updated_at";

    private SessionStore() {}

    public static void saveFromJson(Context ctx, String jsonStr) {
        try {
            JSONObject obj = new JSONObject(jsonStr);
            String cookies = obj.optString("cookies", "");
            String localStorage = obj.optString("localStorage", "{}");
            String token = obj.optString("token", "");
            String url = obj.optString("url", AppConfig.getSiteUrl(ctx));

            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_COOKIES, cookies)
                    .putString(KEY_LOCAL_STORAGE, localStorage)
                    .putString(KEY_TOKEN, token)
                    .putString(KEY_URL, url)
                    .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                    .apply();

            applyCookiesToWebView(url, cookies);
        } catch (Exception ignored) {
        }
    }

    public static void applyCookiesToWebView(String url, String cookies) {
        if (cookies == null || cookies.isEmpty() || url == null) return;
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            String[] parts = cookies.split(";");
            for (String part : parts) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    cm.setCookie(url, trimmed);
                }
            }
            cm.flush();
        } catch (Exception ignored) {
        }
    }

    public static boolean hasSession(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String cookies = sp.getString(KEY_COOKIES, "");
        String token = sp.getString(KEY_TOKEN, "");
        String ls = sp.getString(KEY_LOCAL_STORAGE, "");
        return !cookies.isEmpty() || !token.isEmpty() || (ls.length() > 4);
    }

    public static String getCookies(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_COOKIES, "");
    }

    public static String getLocalStorageJson(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LOCAL_STORAGE, "{}");
    }

    public static String getToken(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, "");
    }

    public static String getSavedUrl(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_URL, AppConfig.getSiteUrl(ctx));
    }

    public static void clear(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
    }
}
