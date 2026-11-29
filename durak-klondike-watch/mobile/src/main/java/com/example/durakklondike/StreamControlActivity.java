package com.example.durakklondike;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Экран телефона: включить/выключить фоновый режим трансляции Дурака на часы. */
public class StreamControlActivity extends Activity {
    private TextView status;
    private Button toggle;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            boolean on = StreamService.running;
            toggle.setText(on ? "Выключить фоновый режим" : "Включить фоновый режим");
            status.setText("Состояние: " + StreamService.status);
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(40, 60, 40, 40);

        TextView info = new TextView(this);
        info.setTextSize(16f);
        info.setText("Дурак для часов\\n\\n1) Нажмите «Включить» — в шторке появится уведомление.\\n"
                + "2) Телефон можно заблокировать и свернуть приложение, но уведомление не закрывайте.\\n"
                + "3) На часах: Дурак → Онлайн → выберите сайт.\\n\\n"
                + "Чтобы Android не усыплял службу, отключите оптимизацию батареи (кнопка ниже).");
        info.setText(info.getText().toString().replace("\\n", "\n"));
        root.addView(info);

        status = new TextView(this);
        status.setTextSize(15f);
        status.setPadding(0, 30, 0, 30);
        root.addView(status);

        toggle = new Button(this);
        toggle.setAllCaps(false);
        toggle.setOnClickListener(v -> {
            if (StreamService.running) stopService(new Intent(this, StreamService.class));
            else {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0)
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                startForegroundService(new Intent(this, StreamService.class));
            }
        });
        root.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button battery = new Button(this);
        battery.setAllCaps(false);
        battery.setText("Отключить оптимизацию батареи");
        battery.setOnClickListener(v -> {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) {
                status.setText("Оптимизация батареи уже отключена");
                return;
            }
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable t) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        });
        root.addView(battery, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button login = new Button(this);
        login.setAllCaps(false);
        login.setText("Старый вход (rstgames)");
        login.setOnClickListener(v -> startActivity(new Intent(this, PhoneAuthActivity.class)));
        root.addView(login, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); h.post(refresh); }
    @Override protected void onPause() { h.removeCallbacks(refresh); super.onPause(); }
}
