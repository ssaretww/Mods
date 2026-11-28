package com.example.durakklondike;

import android.content.Intent;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

/**
 * Принимает сигнал от часов по Bluetooth и открывает экран авторизации на телефоне.
 */
public class PhoneListenerService extends WearableListenerService {
    @Override
    public void onMessageReceived(@NonNull MessageEvent messageEvent) {
        if (AppConfig.PATH_AUTH_REQUEST.equals(messageEvent.getPath())) {
            String urlFromWatch = new String(messageEvent.getData(), StandardCharsets.UTF_8);
            if (!urlFromWatch.isEmpty() && !AppConfig.isPlaceholderUrl(urlFromWatch)) {
                AppConfig.setCustomSiteUrl(this, urlFromWatch);
            }
            Intent intent = new Intent(this, PhoneAuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
        }
    }
}
