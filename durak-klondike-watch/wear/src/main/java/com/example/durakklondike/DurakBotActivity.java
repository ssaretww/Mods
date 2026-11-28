package com.example.durakklondike;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/** Офлайн-Дурак против бота. Выход только через меню → «Выход». */
public class DurakBotActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new DurakBotView(this));
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e); }
    @Override public boolean onKeyUp(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyUp(k, e); }
}
