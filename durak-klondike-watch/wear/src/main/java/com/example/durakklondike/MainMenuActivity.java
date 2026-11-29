package com.example.durakklondike;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

public class MainMenuActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new MainMenuView(this, new MainMenuView.Listener() {
            @Override
            public void onSelectDurak() {
                startActivity(new Intent(MainMenuActivity.this, DurakModeActivity.class));
            }

            @Override
            public void onSelectKlondike() {
                startActivity(new Intent(MainMenuActivity.this, KlondikeActivity.class));
            }

            @Override
            public void onExitApp() {
                finishAffinity();
            }
        }));
        final String crash = CrashApp.takeLastCrash(this);
        if (crash != null) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Ошибка прошлого запуска")
                    .setMessage(crash)
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    // Блокировка системной кнопки "Назад" — выход только по кнопке "Выход"
    @Override
    public void onBackPressed() { }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return keyCode == KeyEvent.KEYCODE_BACK || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return keyCode == KeyEvent.KEYCODE_BACK || super.onKeyUp(keyCode, event);
    }
}
