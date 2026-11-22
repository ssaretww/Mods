package com.realisticfx;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RealisticFx implements ModInitializer {
	public static final String MOD_ID = "realisticfx";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Realistic FX loaded (client-side visual mod)");
	}
}
