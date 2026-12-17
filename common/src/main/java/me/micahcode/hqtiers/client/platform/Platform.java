package me.micahcode.hqtiers.client.platform;

import java.nio.file.Path;
import java.util.ServiceLoader;

// one implementation per loader, picked up through META-INF/services
public interface Platform {
    Platform INSTANCE = ServiceLoader.load(Platform.class, Platform.class.getClassLoader())
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No HQTiers platform implementation found"));

    String name();

    Path configDir();

    boolean isModLoaded(String modId);
}
