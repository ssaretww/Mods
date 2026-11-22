package com.realisticfx.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Screen colour grading, vignette and lightning flash (works with and without shaders). */
public final class FxOverlay {
	private FxOverlay() {}

	public static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		FxConfig c = FxConfig.get();
		if (!c.masterEnabled || mc.level == null) return;

		int w = g.guiWidth();
		int h = g.guiHeight();

		if (c.colorGrading && c.season != FxConfig.Season.OFF) {
			int rgb = switch (c.season) {
				case WINTER -> 0x6FA8FF;
				case AUTUMN -> 0xFF9A3C;
				case HALLOWEEN -> 0xA24BFF;
				default -> 0xFFFFFF;
			};
			int a = (int) (10 + c.gradingStrength * 34);
			g.fill(0, 0, w, h, (a << 24) | rgb);
		}

		if (c.vignette > 0.01f) {
			int bands = 24;
			int th = Math.max(1, Math.round(Math.min(w, h) * 0.2f / bands));
			for (int i = 0; i < bands; i++) {
				float t = 1.0f - i / (float) bands;
				int a = (int) (255 * Math.min(1f, c.vignette * 0.9f) * t * t);
				if (a <= 0) continue;
				int col = a << 24;
				g.fill(0, i * th, w, (i + 1) * th, col);
				g.fill(0, h - (i + 1) * th, w, h - i * th, col);
				g.fill(i * th, 0, (i + 1) * th, h, col);
				g.fill(w - (i + 1) * th, 0, w - i * th, h, col);
			}
		}

		if (FxWeather.flashAlpha > 0.01f) {
			int a = (int) (Math.min(1f, FxWeather.flashAlpha) * 255);
			g.fill(0, 0, w, h, (a << 24) | 0xE6EEFF);
		}
	}
}
