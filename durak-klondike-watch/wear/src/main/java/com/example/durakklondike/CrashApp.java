package com.example.durakklondike;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Сохраняет текст последней ошибки, чтобы показать её при следующем запуске. */
public class CrashApp extends Application {
    static final String PREFS = "crash_prefs", KEY = "last_crash";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String s = sw.toString();
                if (s.length() > 2500) s = s.substring(0, 2500);
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, s).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    static String takeLastCrash(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String s = sp.getString(KEY, null);
        if (s != null) sp.edit().remove(KEY).apply();
        return s;
    }
}
