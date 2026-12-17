package me.micahcode.hqtiers.client;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class HqTiersMinecraftCompat {
	private HqTiersMinecraftCompat() {
	}

	public static UUID profileId(GameProfile profile) {
		try {
			return (UUID) GameProfile.class.getMethod("id").invoke(profile);
		} catch (ReflectiveOperationException ignored) {
			try {
				return (UUID) GameProfile.class.getMethod("getId").invoke(profile);
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("Could not read Minecraft profile UUID.", exception);
			}
		}
	}

	public static String profileName(GameProfile profile) {
		try {
			return (String) GameProfile.class.getMethod("name").invoke(profile);
		} catch (ReflectiveOperationException ignored) {
			try {
				return (String) GameProfile.class.getMethod("getName").invoke(profile);
			} catch (ReflectiveOperationException exception) {
				throw new IllegalStateException("Could not read Minecraft profile name.", exception);
			}
		}
	}

	public static Style fontStyle(Identifier fontId) {
		for (Method method : Style.class.getMethods()) {
			if (!method.getReturnType().isAssignableFrom(Style.class)) continue;
			if (method.getParameterCount() != 1) continue;

			Class<?> paramType = method.getParameterTypes()[0];

			if (paramType.isAssignableFrom(fontId.getClass())) {
				try {
					Object result = method.invoke(Style.EMPTY, fontId);
					if (result instanceof Style s) return s;
				} catch (Exception ignored) {}
			}

			try {
				Constructor<?> ctor = paramType.getConstructor(fontId.getClass());
				Object wrapped = ctor.newInstance(fontId);
				Object result = method.invoke(Style.EMPTY, wrapped);
				if (result instanceof Style s) return s;
			} catch (Exception ignored) {}

			for (Class<?> inner : paramType.getDeclaredClasses()) {
				try {
					Constructor<?> ctor = inner.getConstructor(fontId.getClass());
					Object wrapped = ctor.newInstance(fontId);
					Object result = method.invoke(Style.EMPTY, wrapped);
					if (result instanceof Style s) return s;
				} catch (Exception ignored) {}
			}
		}

		return Style.EMPTY;
	}

	// don't register this here, neoforge wants it registered through its event (see the loader entrypoints)
	public static final KeyMapping.Category KEY_CATEGORY =
			new KeyMapping.Category(Identifier.fromNamespaceAndPath("hqtiers", "keybinds"));

	public static KeyMapping keyBinding(String translationKey, int code) {
		return new KeyMapping(translationKey, InputConstants.Type.KEYBOARD, code, KEY_CATEGORY);
	}
}