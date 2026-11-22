package com.realisticfx.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Function;

/** In-game settings screen (default key: O). */
public class FxScreen extends Screen {
	private final Screen parent;
	private int page = 0;

	public FxScreen(Screen parent) {
		super(Component.literal("Realistic FX"));
		this.parent = parent;
	}

	private static String tabName(int i) {
		return switch (i) {
			case 0 -> L.s("Atmosphere", "Атмосфера");
			case 1 -> L.s("Weather", "Погода");
			case 2 -> L.s("Particles", "Частицы");
			default -> L.s("Visuals", "Картинка");
		};
	}

	@Override
	protected void init() {
		FxConfig c = FxConfig.get();
		int cx = this.width / 2;

		for (int i = 0; i < 4; i++) {
			final int idx = i;
			Button b = Button.builder(Component.literal(tabName(i)), btn -> {
				page = idx;
				rebuildWidgets();
			}).bounds(cx - 158 + i * 80, 28, 76, 20).build();
			b.active = i != page;
			addRenderableWidget(b);
		}

		int lx = cx - 155;
		int rx = cx + 5;
		int y = 58;
		int dy = 24;

		switch (page) {
			case 0 -> {
				toggle(lx, y, L.t("Mod enabled", "Мод включён"), c.masterEnabled, v -> c.masterEnabled = v);
				cycle(rx, y, L.t("Season", "Атмосфера"), FxConfig.Season.values(), c.season, FxScreen::seasonName, v -> c.season = v);
				toggle(lx, y + dy, L.t("New Year fireworks", "Новогодние салюты"), c.newYearFireworks, v -> c.newYearFireworks = v);
				slider(rx, y + dy, L.t("Fireworks every (s)", "Салют раз в (с)"), 10, 120, c.fireworkIntervalSec, 0, v -> c.fireworkIntervalSec = (int) v);
				toggle(lx, y + dy * 2, L.t("Spooky sounds", "Жуткие звуки"), c.spookySounds, v -> c.spookySounds = v);
			}
			case 1 -> {
				cycle(lx, y, L.t("Weather", "Погода"), FxConfig.WeatherMode.values(), c.weather, FxScreen::weatherName, v -> c.weather = v);
				toggle(rx, y, L.t("Lightning flashes", "Вспышки молний"), c.lightningFlash, v -> c.lightningFlash = v);
				slider(lx, y + dy, L.t("Thunder volume", "Громкость грома"), 0, 1.5, c.thunderVolume, 2, v -> c.thunderVolume = (float) v);
				slider(rx, y + dy, L.t("Flash brightness", "Яркость вспышки"), 0, 1, c.flashBrightness, 2, v -> c.flashBrightness = (float) v);
			}
			case 2 -> {
				toggle(lx, y, L.t("Ambient particles", "Частицы вокруг"), c.ambientParticles, v -> c.ambientParticles = v);
				toggle(rx, y, L.t("Seasonal particles", "Сезонные частицы"), c.seasonalParticles, v -> c.seasonalParticles = v);
				toggle(lx, y + dy, L.t("Dust motes (day)", "Пылинки (день)"), c.dustMotes, v -> c.dustMotes = v);
				toggle(rx, y + dy, L.t("Fireflies (night)", "Светлячки (ночь)"), c.fireflies, v -> c.fireflies = v);
				slider(lx, y + dy * 2, L.t("Range (blocks)", "Дальность (блоки)"), 8, 64, c.particleRange, 0, v -> c.particleRange = (int) v);
				slider(rx, y + dy * 2, L.t("Density", "Плотность"), 0, 2, c.particleDensity, 2, v -> c.particleDensity = (float) v);
				slider(lx, y + dy * 3, L.t("Amount per tick", "Количество за тик"), 1, 40, c.particleAmount, 0, v -> c.particleAmount = (int) v);
				slider(rx, y + dy * 3, L.t("Drift speed", "Скорость ветра"), 0.2, 3, c.particleSpeed, 2, v -> c.particleSpeed = (float) v);
			}
			default -> {
				toggle(lx, y, L.t("Colour grading", "Цветокоррекция"), c.colorGrading, v -> c.colorGrading = v);
				slider(rx, y, L.t("Grading strength", "Сила цветокора"), 0, 1, c.gradingStrength, 2, v -> c.gradingStrength = (float) v);
				slider(lx, y + dy, L.t("Vignette", "Виньетка"), 0, 1, c.vignette, 2, v -> c.vignette = (float) v);
				addRenderableWidget(Button.builder(L.t("Reset all", "Сбросить всё"), b -> {
					FxConfig.INSTANCE = new FxConfig();
					rebuildWidgets();
				}).bounds(rx, y + dy, 150, 20).build());
			}
		}

		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds(cx - 100, this.height - 28, 200, 20).build());
	}

	private static Component seasonName(FxConfig.Season s) {
		return switch (s) {
			case OFF -> L.t("Off", "Выкл");
			case WINTER -> L.t("Winter / New Year", "Зима / Новый год");
			case AUTUMN -> L.t("Autumn", "Осень");
			case HALLOWEEN -> L.t("Halloween", "Хэллоуин");
		};
	}

	private static Component weatherName(FxConfig.WeatherMode m) {
		return switch (m) {
			case AUTO -> L.t("Server / vanilla", "Как в игре");
			case CLEAR -> L.t("Always clear", "Всегда ясно");
			case RAIN -> L.t("Rain", "Дождь");
			case THUNDER -> L.t("Thunderstorm", "Гроза");
		};
	}

	private void toggle(int x, int y, Component name, boolean initial, Consumer<Boolean> set) {
		addRenderableWidget(CycleButton.onOffBuilder(initial).create(x, y, 150, 20, name, (b, v) -> set.accept(v)));
	}

	private <T> void cycle(int x, int y, Component name, T[] values, T initial, Function<T, Component> label, Consumer<T> set) {
		addRenderableWidget(CycleButton.<T>builder(label).withValues(values).withInitialValue(initial)
				.create(x, y, 150, 20, name, (b, v) -> set.accept(v)));
	}

	private void slider(int x, int y, Component name, double min, double max, double cur, int decimals, DoubleConsumer set) {
		addRenderableWidget(new FxSlider(x, y, 150, 20, name, min, max, cur, decimals, set));
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		g.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
	}

	@Override
	public void onClose() {
		FxConfig.save();
		Minecraft.getInstance().setScreen(parent);
	}

	private static class FxSlider extends AbstractSliderButton {
		private final Component name;
		private final double min;
		private final double max;
		private final int decimals;
		private final DoubleConsumer set;

		FxSlider(int x, int y, int w, int h, Component name, double min, double max, double cur, int decimals, DoubleConsumer set) {
			super(x, y, w, h, Component.empty(), Mth.clamp((cur - min) / (max - min), 0.0, 1.0));
			this.name = name;
			this.min = min;
			this.max = max;
			this.decimals = decimals;
			this.set = set;
			updateMessage();
		}

		private double real() {
			double v = min + this.value * (max - min);
			double k = Math.pow(10, decimals);
			return Math.round(v * k) / k;
		}

		@Override
		protected void updateMessage() {
			if (name == null) return;
			String s = decimals == 0 ? String.valueOf((long) real()) : String.format("%." + decimals + "f", real());
			setMessage(Component.empty().append(name).append(": " + s));
		}

		@Override
		protected void applyValue() {
			set.accept(real());
		}
	}
}
