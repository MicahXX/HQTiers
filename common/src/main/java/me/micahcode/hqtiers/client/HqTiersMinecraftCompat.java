package me.micahcode.hqtiers.client;


import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class HqTiersMinecraftCompat {
	private HqTiersMinecraftCompat() {
	}

	// don't register this here, neoforge wants it registered through its event (see the loader entrypoints)
	public static final KeyMapping.Category KEY_CATEGORY =
			new KeyMapping.Category(Identifier.fromNamespaceAndPath("hqtiers", "keybinds"));

	public static KeyMapping keyBinding(String translationKey, int code) {
		return new KeyMapping(translationKey, InputConstants.Type.KEYBOARD, code, KEY_CATEGORY);
	}
}