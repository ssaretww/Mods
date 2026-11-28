package com.example.durakklondike;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/** Выбор режима Дурака: против бота (офлайн) или онлайн. */
public class DurakModeActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new PillMenuView(this, "ДУРАК",
                new String[]{"Против бота", "Онлайн", "Назад"},
                new int[][]{{0xFF34C46A, 0xFF17803F}, {0xFF2F8CFF, 0xFF1550B8}, {0xFF5B6770, 0xFF37474F}},
                idx -> {
                    if (idx == 0) startActivity(new Intent(this, DurakBotActivity.class));
                    else if (idx == 1) {
                        startActivity(new Intent(this, SessionStore.hasSession(this)
                                ? DurakGameActivity.class : DurakAuthActivity.class));
                    } else finish();
                }));
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e); }
    @Override public boolean onKeyUp(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyUp(k, e); }
}
