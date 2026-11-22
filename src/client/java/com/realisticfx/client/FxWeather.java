package com.realisticfx.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Client-side weather override (rain / thunder / clear) + lightning flashes and thunder sound. */
public final class FxWeather {
	private FxWeather() {}

	public static float flashAlpha = 0f;

	private static final RandomSource R = RandomSource.create();
	private static boolean wasOverriding = false;
	private static float rain = 0f;
	private static float thunder = 0f;
	private static int nextFlash = 200;
	private static int secondFlash = -1;
	private static int thunderDelay = -1;

	private static float approach(float cur, float target, float step) {
		return cur + Mth.clamp(target - cur, -step, step);
	}

	public static void tick(Minecraft mc) {
		flashAlpha *= 0.7f;
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		if (level == null || p == null || mc.isPaused()) return;
		FxConfig c = FxConfig.get();

		boolean override = c.masterEnabled && c.weather != FxConfig.WeatherMode.AUTO;
		if (override) {
			if (!wasOverriding) {
				rain = level.getRainLevel(1.0f);
				thunder = level.getThunderLevel(1.0f);
			}
			float tr = c.weather == FxConfig.WeatherMode.CLEAR ? 0f : 1f;
			float tt = c.weather == FxConfig.WeatherMode.THUNDER ? 1f : 0f;
			rain = approach(rain, tr, 0.01f);
			thunder = approach(thunder, tt, 0.01f);
			level.setRainLevel(rain);
			level.setThunderLevel(thunder);
		}
		wasOverriding = override;

		// Own lightning only in forced-thunder mode (real thunderstorms already have server bolts).
		if (override && c.weather == FxConfig.WeatherMode.THUNDER && c.lightningFlash && thunder > 0.6f) {
			if (--nextFlash <= 0) {
				nextFlash = 120 + R.nextInt(380);
				flash(level, c);
				secondFlash = 4 + R.nextInt(4);
				thunderDelay = 15 + R.nextInt(90);
			}
			if (secondFlash > 0 && --secondFlash == 0) {
				flash(level, c);
			}
			if (thunderDelay > 0 && --thunderDelay == 0) {
				float vol = 4.0f * c.thunderVolume;
				level.playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER,
						SoundSource.WEATHER, vol, 0.7f + R.nextFloat() * 0.3f, false);
			}
		}
	}

	private static void flash(ClientLevel level, FxConfig c) {
		level.setSkyFlashTime(2);
		flashAlpha = c.flashBrightness * 0.6f;
	}
}
