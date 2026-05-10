package com.example.verifybypass;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Unified configuration loader for the open-source version of VerifyBypass.
 * Reads config/verifybypass/opensource.json (or ~/.verifybypass/opensource.json as fallback).
 * If the file does not exist, generates a template with placeholder values.
 */
public class OpenSourceConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static ConfigData data;
    private static File configFile;

    // ========== Load / Init ==========

    public static void load() {
        configFile = resolveConfigFile();
        if (!configFile.exists()) {
            DebugLogger.log("[OpenSourceConfig] Config not found at " + configFile.getAbsolutePath() + ", generating template...");
            saveTemplate(configFile);
            DebugLogger.log("[OpenSourceConfig] Template generated. Please edit and restart the game.");
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(configFile), StandardCharsets.UTF_8))) {
            data = GSON.fromJson(reader, ConfigData.class);
            if (data == null) data = new ConfigData();
            DebugLogger.log("[OpenSourceConfig] Loaded config from " + configFile.getAbsolutePath());
        } catch (Exception e) {
            DebugLogger.err("[OpenSourceConfig] Failed to load config", e);
            data = new ConfigData();
        }
    }

    private static File resolveConfigFile() {
        File mcDir = null;
        try {
            mcDir = net.minecraft.client.Minecraft.getMinecraft().mcDataDir;
        } catch (Throwable ignored) {}
        if (mcDir != null) {
            return new File(mcDir, "config/verifybypass/opensource.json");
        }
        return new File(System.getProperty("user.home"), ".verifybypass/opensource.json");
    }

    private static void saveTemplate(File file) {
        try {
            file.getParentFile().mkdirs();
            ConfigData template = createDefaultTemplate();
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
                writer.write(GSON.toJson(template));
            }
        } catch (Exception e) {
            DebugLogger.err("[OpenSourceConfig] Failed to write template", e);
        }
    }

    // ========== Data Classes ==========

    public static class ConfigData {
        @SerializedName("_comment")
        public String comment = "VerifyBypass Open-Source Config. Fill in your own values.";
        public ServerConfig server = new ServerConfig();
        public List<ModelConfigEntry> models = new ArrayList<>();
        public OcrConfig ocr = new OcrConfig();
        public SecureConfigEntry secureConfig = new SecureConfigEntry();
        public VerifyHandlerConfig verifyHandler = new VerifyHandlerConfig();
    }

    public static class ServerConfig {
        public String baseUrl = "https://your-server.com:17435";
        public EndpointsConfig endpoints = new EndpointsConfig();
        public String aesKey = "Your16CharAESKey";
        public String licenseFilePath = null;
        public String syncFilePath = null;
        public int connectTimeoutMs = 5000;
        public int readTimeoutMs = 5000;
        public long heartbeatIntervalMs = 1800000L;
    }

    public static class EndpointsConfig {
        public String activate = "/api/client/activate";
        public String verify = "/api/client/verify";
        public String heartbeat = "/api/client/heartbeat";
        public String checkClass = "/api/client/checkclass";
    }

    public static class ModelConfigEntry {
        public String name;
        public String format;
        public String url;
        public String key;
        public String key2;
        public String key3;
        public String model;
        public String systemPrompt;
        public boolean stream = false;
        public JsonObject customPayload;
    }

    public static class OcrConfig {
        public int canvasWidth = 480;
        public int canvasHeight = 80;
        public int maxTokens = 4096;
        public String prompt = "<image>\n<|grounding|>OCR this image.";
        public String defaultModel = "";
        public int connectTimeoutMs = 10000;
        public int readTimeoutMs = 60000;
    }

    public static class SecureConfigEntry {
        public String fragA = null;
        public String fragB = null;
    }

    public static class VerifyHandlerConfig {
        public String targetGuiClass = "wangyifan.adventureworld.client.gui.GuiCustomScreen";
        public String baritoneClass = "baritone.api.BaritoneAPI";
    }

    // ========== Getters ==========

    public static String getServerBaseUrl() {
        return data != null && data.server != null && data.server.baseUrl != null ? data.server.baseUrl : "";
    }

    public static String getEndpointActivate() {
        return getEndpoint("activate");
    }

    public static String getEndpointVerify() {
        return getEndpoint("verify");
    }

    public static String getEndpointHeartbeat() {
        return getEndpoint("heartbeat");
    }

    public static String getEndpointCheckClass() {
        return getEndpoint("checkclass");
    }

    private static String getEndpoint(String name) {
        if (data == null || data.server == null || data.server.endpoints == null) return "/api/client/" + name;
        switch (name) {
            case "activate": return data.server.endpoints.activate != null ? data.server.endpoints.activate : "/api/client/activate";
            case "verify": return data.server.endpoints.verify != null ? data.server.endpoints.verify : "/api/client/verify";
            case "heartbeat": return data.server.endpoints.heartbeat != null ? data.server.endpoints.heartbeat : "/api/client/heartbeat";
            case "checkclass": return data.server.endpoints.checkClass != null ? data.server.endpoints.checkClass : "/api/client/checkclass";
            default: return "/api/client/" + name;
        }
    }

    public static String getServerAesKey() {
        return data != null && data.server != null && data.server.aesKey != null ? data.server.aesKey : "";
    }

    public static String getLicenseFilePath() {
        return data != null && data.server != null ? data.server.licenseFilePath : null;
    }

    public static String getSyncFilePath() {
        return data != null && data.server != null ? data.server.syncFilePath : null;
    }

    public static int getServerConnectTimeout() {
        return data != null && data.server != null ? data.server.connectTimeoutMs : 5000;
    }

    public static int getServerReadTimeout() {
        return data != null && data.server != null ? data.server.readTimeoutMs : 5000;
    }

    public static long getHeartbeatInterval() {
        return data != null && data.server != null ? data.server.heartbeatIntervalMs : 1800000L;
    }

    public static List<ModelConfigEntry> getModels() {
        return data != null && data.models != null ? data.models : new ArrayList<ModelConfigEntry>();
    }

    public static int getOcrCanvasWidth() {
        return data != null && data.ocr != null ? data.ocr.canvasWidth : 480;
    }

    public static int getOcrCanvasHeight() {
        return data != null && data.ocr != null ? data.ocr.canvasHeight : 80;
    }

    public static int getOcrMaxTokens() {
        return data != null && data.ocr != null ? data.ocr.maxTokens : 4096;
    }

    public static String getOcrPrompt() {
        return data != null && data.ocr != null && data.ocr.prompt != null ? data.ocr.prompt : "<image>\n<|grounding|>OCR this image.";
    }

    public static String getOcrDefaultModel() {
        return data != null && data.ocr != null && data.ocr.defaultModel != null ? data.ocr.defaultModel : "";
    }

    public static int getOcrConnectTimeout() {
        return data != null && data.ocr != null ? data.ocr.connectTimeoutMs : 10000;
    }

    public static int getOcrReadTimeout() {
        return data != null && data.ocr != null ? data.ocr.readTimeoutMs : 60000;
    }

    public static String getSecureFragA() {
        return data != null && data.secureConfig != null ? data.secureConfig.fragA : null;
    }

    public static String getSecureFragB() {
        return data != null && data.secureConfig != null ? data.secureConfig.fragB : null;
    }

    public static String getTargetGuiClass() {
        return data != null && data.verifyHandler != null && data.verifyHandler.targetGuiClass != null
                ? data.verifyHandler.targetGuiClass : "wangyifan.adventureworld.client.gui.GuiCustomScreen";
    }

    public static String getBaritoneClass() {
        return data != null && data.verifyHandler != null && data.verifyHandler.baritoneClass != null
                ? data.verifyHandler.baritoneClass : "baritone.api.BaritoneAPI";
    }

    // ========== Template Factory ==========

    private static ConfigData createDefaultTemplate() {
        ConfigData cfg = new ConfigData();

        cfg.server = new ServerConfig();
        cfg.server.baseUrl = "https://your-server.com:17435";
        cfg.server.aesKey = "Your16CharAESKey";
        cfg.server.licenseFilePath = null;
        cfg.server.syncFilePath = null;

        cfg.models = new ArrayList<>();

        cfg.ocr = new OcrConfig();
        cfg.secureConfig = new SecureConfigEntry();
        cfg.verifyHandler = new VerifyHandlerConfig();

        return cfg;
    }
}
