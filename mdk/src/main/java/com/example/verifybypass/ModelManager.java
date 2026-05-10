package com.example.verifybypass;

import java.util.ArrayList;
import java.util.List;

public class ModelManager {
    private static final List<ModelConfig> models = new ArrayList<>();
    private static ModelConfig activeModel = null;

    public static void init() {
        models.clear();
        List<OpenSourceConfig.ModelConfigEntry> entries = OpenSourceConfig.getModels();
        if (entries != null && !entries.isEmpty()) {
            for (OpenSourceConfig.ModelConfigEntry e : entries) {
                if (e.name == null || e.name.isEmpty()) continue;
                ModelConfig m = new ModelConfig(e.name, e.format, e.url, e.key, e.model, e.systemPrompt);
                m.key2 = e.key2 != null ? e.key2 : "";
                m.key3 = e.key3 != null ? e.key3 : "";
                m.stream = e.stream;
                m.customPayload = e.customPayload;
                models.add(m);
            }
        }
        if (models.isEmpty()) {
            DebugLogger.err("[VerifyBypass] No models configured! Please edit opensource.json and add at least one model.");
        }
        refreshActiveModel();
        DebugLogger.log("[VerifyBypass] Loaded " + models.size() + " models, active=" + (activeModel != null ? activeModel.name : "none"));
    }

    public static List<ModelConfig> getModels() {
        return new ArrayList<>(models);
    }

    public static ModelConfig getActiveModel() {
        return activeModel;
    }

    public static void refreshActiveModel() {
        String name = ModConfig.apiType;
        activeModel = findByName(name);
        if (activeModel == null && !models.isEmpty()) {
            activeModel = models.get(0);
            ModConfig.apiType = activeModel.name;
        }
    }

    public static ModelConfig findByName(String name) {
        if (name == null) return null;
        for (ModelConfig m : models) {
            if (m.name.equalsIgnoreCase(name)) {
                return m;
            }
        }
        return null;
    }

    public static List<String> getModelNames() {
        List<String> names = new ArrayList<>();
        for (ModelConfig m : models) {
            names.add(m.name);
        }
        return names;
    }
}
