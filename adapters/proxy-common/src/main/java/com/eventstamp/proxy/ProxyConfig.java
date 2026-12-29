package com.eventstamp.proxy;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Both proxies respect the local opt-out and the global bStats setting. */
public final class ProxyConfig {
    private ProxyConfig() {}

    public static boolean metricsEnabled(Path pluginDir) throws IOException {
        Path config = pluginDir.resolve("config.properties");
        if (Files.notExists(config)) {
            Files.write(config, ("# Set to false to disable bStats. No recording or stamp data is sent.\n" +
                "bstats: true\n").getBytes(UTF_8), StandardOpenOption.CREATE_NEW);
            return true;
        }
        return enabled(config, "bstats");
    }

    // Velocity's bStats implementation recreates a config without a server UUID.
    // Preserve an administrator's opt-out even when that file contains only enabled=false.
    public static boolean velocityAllowsMetrics(Path pluginDir) throws IOException {
        Path global = pluginDir.resolveSibling("bStats").resolve("config.txt");
        return Files.notExists(global) || enabled(global, "enabled");
    }

    private static boolean enabled(Path config, String key) throws IOException {
        Properties settings = new Properties();
        try (Reader reader = Files.newBufferedReader(config, UTF_8)) {
            settings.load(reader);
        }
        return Boolean.parseBoolean(settings.getProperty(key, "true").trim());
    }
}
