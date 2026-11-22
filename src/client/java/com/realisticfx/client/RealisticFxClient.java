package com.realisticfx.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

public class RealisticFxClient implements ClientModInitializer {
	public static KeyMapping OPEN_MENU;

	@Override
	public void onInitializeClient() {
		FxConfig.load();

		OPEN_MENU = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.realisticfx.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.realisticfx"));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN_MENU.consumeClick()) {
				mc.setScreen(new FxScreen(mc.screen));
			}
			FxWeather.tick(mc);
			FxParticles.tick(mc);
		});

		HudRenderCallback.EVENT.register(FxOverlay::render);
	}
}
