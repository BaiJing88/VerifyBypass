package com.example.verifybypass;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Consumer;

public class SyncManager {
    private static File SYNC_FILE;
    private static final String OWN_ID = ManagementFactory.getRuntimeMXBean().getName();
    private static long lastTimestamp = 0;
    private static Thread watcherThread = null;
    private static volatile boolean running = false;

    private static File getSyncFile() {
        if (SYNC_FILE == null) {
            String cfgPath = OpenSourceConfig.getSyncFilePath();
            if (cfgPath != null && !cfgPath.isEmpty()) {
                SYNC_FILE = new File(cfgPath);
            } else {
                // \u4f7f\u7528\u7528\u6237\u4e3b\u76ee\u5f55\u4e0b\u7684\u5168\u5c40\u8def\u5f84\uff0c\u786e\u4fdd\u591a\u4e2a\u5ba2\u6237\u7aef\u5b9e\u4f8b\u5171\u7528\u540c\u4e00\u4e2a\u540c\u6b65\u6587\u4ef6
                SYNC_FILE = new File(System.getProperty("user.home"), ".verifybypass/ai.sync");
            }
        }
        return SYNC_FILE;
    }

    public static void setState(boolean enabled) {
        try {
            File file = getSyncFile();
            file.getParentFile().mkdirs();
            String content = "timestamp=" + System.currentTimeMillis()
                    + "\nenabled=" + enabled
                    + "\nsource=" + OWN_ID;
            Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            DebugLogger.err("Sync exception", e);
        }
    }

    public static Boolean checkSync() {
        try {
            File file = getSyncFile();
            if (!file.exists()) return null;
            String content = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            String[] lines = content.split("\n");
            if (lines.length < 3) return null;

            long timestamp = 0;
            boolean enabled = false;
            String source = "";

            for (String line : lines) {
                if (line.startsWith("timestamp=")) {
                    timestamp = Long.parseLong(line.substring(10));
                } else if (line.startsWith("enabled=")) {
                    enabled = Boolean.parseBoolean(line.substring(8));
                } else if (line.startsWith("source=")) {
                    source = line.substring(7);
                }
            }

            if (OWN_ID.equals(source)) return null;
            if (timestamp <= lastTimestamp) return null;

            lastTimestamp = timestamp;
            return enabled;
        } catch (Exception e) {
            return null;
        }
    }

    public static void startWatcher(Consumer<Boolean> callback) {
        if (running) return;
        running = true;
        watcherThread = new Thread(() -> {
            while (running) {
                try {
                    Boolean state = checkSync();
                    if (state != null) {
                        callback.accept(state);
                    }
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    break;
                } catch (Exception e) {
                    DebugLogger.err("Sync exception", e);
                }
            }
        }, "VerifyBypass-Sync-Watcher");
        watcherThread.setDaemon(true);
        watcherThread.start();
    }

    public static void stopWatcher() {
        running = false;
        if (watcherThread != null) {
            watcherThread.interrupt();
        }
    }
}
