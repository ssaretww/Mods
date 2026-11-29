package com.example.durakklondike;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/**
 * Выбор сайта онлайн-Дурака (игра против живых людей). Обе площадки дают гостевой аккаунт
 * без регистрации, поэтому вход через телефон не обязателен.
 */
public class DurakSitesActivity extends Activity {
    static final String[] URLS = {"https://durak-play.ru/", "https://durakgames.ru/"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new PillMenuView(this, "ОНЛАЙН: ВЫБОР САЙТА",
                new String[]{"durak-play.ru", "durakgames.ru", "Назад"},
                new int[][]{{0xFF2F8CFF, 0xFF1550B8}, {0xFF34C46A, 0xFF17803F}, {0xFF5B6770, 0xFF37474F}},
                idx -> {
                    if (idx < URLS.length) {
                        AppConfig.setCustomSiteUrl(this, URLS[idx]);
                        startActivity(new Intent(this, DurakGameActivity.class));
                    } else finish();
                }));
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e); }
    @Override public boolean onKeyUp(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyUp(k, e); }
}
