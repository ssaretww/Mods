package com.realisticfx.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Tiny RU/EN helper: picks the string by the game language. */
final class L {
	private L() {}

	static boolean ru() {
		String l = Minecraft.getInstance().options.languageCode;
		return l != null && l.startsWith("ru");
	}

	static String s(String en, String ru) {
		return ru() ? ru : en;
	}

	static Component t(String en, String ru) {
		return Component.literal(s(en, ru));
	}
}
