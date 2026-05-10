package com.example.verifybypass;

import com.google.gson.JsonObject;

public class ModelConfig {
    public String name;
    public String format;
    public String url;
    public String key;
    public String key2;
    public String key3;
    public String model;
    public String systemPrompt;
    public boolean stream = true;
    public JsonObject customPayload;

    public ModelConfig() {}

    public ModelConfig(String name, String format, String url, String key, String model, String systemPrompt) {
        this.name = name;
        this.format = format;
        this.url = url;
        this.key = key;
        this.model = model;
        this.systemPrompt = systemPrompt;
        this.stream = true;
    }
}
