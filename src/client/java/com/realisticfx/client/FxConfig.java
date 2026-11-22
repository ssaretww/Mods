package com.realisticfx.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.realisticfx.RealisticFx;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** All mod settings. Saved to config/realisticfx.json */
public class FxConfig {
	public enum Season { OFF, WINTER, AUTUMN, HALLOWEEN }
	public enum WeatherMode { AUTO, CLEAR, RAIN, THUNDER }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("realisticfx.json");
	public static FxConfig INSTANCE = new FxConfig();

	// ---- general / atmosphere ----
	public boolean masterEnabled = true;
	public Season season = Season.OFF;
	public boolean newYearFireworks = true;
	public int fireworkIntervalSec = 30;
	public boolean spookySounds = false;

	// ---- weather ----
	public WeatherMode weather = WeatherMode.AUTO;
	public boolean lightningFlash = true;
	public float thunderVolume = 1.0f;
	public float flashBrightness = 0.5f;

	// ---- particles ----
	public boolean ambientParticles = true;
	public boolean dustMotes = true;
	public boolean fireflies = true;
	public boolean seasonalParticles = true;
	public int particleRange = 24;
	public float particleDensity = 1.0f;
	public int particleAmount = 6;
	public float particleSpeed = 1.0f;

	// ---- screen ----
	public boolean colorGrading = true;
	public float gradingStrength = 0.5f;
	public float vignette = 0.25f;

	public static FxConfig get() {
		return INSTANCE;
	}

	public static void load() {
		try {
			if (Files.exists(FILE)) {
				FxConfig c = GSON.fromJson(Files.readString(FILE), FxConfig.class);
				if (c != null) INSTANCE = c;
			}
		} catch (Exception e) {
			RealisticFx.LOGGER.warn("Could not read config, using defaults", e);
		}
		save();
	}

	public static void save() {
		try {
			Files.writeString(FILE, GSON.toJson(INSTANCE));
		} catch (IOException e) {
			RealisticFx.LOGGER.warn("Could not save config", e);
		}
	}
}
