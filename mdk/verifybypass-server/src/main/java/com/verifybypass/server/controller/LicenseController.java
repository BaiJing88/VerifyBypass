package com.verifybypass.server.controller;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.verifybypass.server.entity.License;
import com.verifybypass.server.service.LicenseService;
import com.verifybypass.server.util.AesUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class LicenseController {
    private final LicenseService service;
    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, new JsonSerializer<LocalDateTime>() {
                @Override
                public JsonPrimitive serialize(LocalDateTime src, Type typeOfSrc, JsonSerializationContext context) {
                    return new JsonPrimitive(src.toString());
                }
            })
            .create();

    @Value("${verifybypass.admin-key}")
    private String adminKey;

    @Value("${verifybypass.aes-key}")
    private String aesKey;

    public LicenseController(LicenseService service) {
        this.service = service;
    }

    private boolean checkAuth(String key) {
        return adminKey.equals(key);
    }

    @PostMapping("/list")
    public ResponseEntity<String> list(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("error", "Unauthorized")));
            }
            List<License> list = service.listAll();
            return ResponseEntity.ok(encryptResponse(list));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(encryptResponse(Map.of("error", "Decryption failed: " + e.getClass().getSimpleName() + " - " + e.getMessage())));
        }
    }

    @PostMapping("/generate")
    public ResponseEntity<String> generate(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            int count = req.get("count").getAsInt();
            int days = req.get("days").getAsInt();
            String remark = req.has("remark") ? req.get("remark").getAsString() : "";
            List<License> list = service.generateBatch(count, days, remark);
            return ResponseEntity.ok(encryptResponse(list));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/delete")
    public ResponseEntity<String> delete(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            boolean ok = service.delete(req.get("id").getAsLong());
            return ResponseEntity.ok(encryptResponse(Map.of("success", ok)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/disable")
    public ResponseEntity<String> disable(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            boolean ok = service.disable(req.get("id").getAsLong());
            return ResponseEntity.ok(encryptResponse(Map.of("success", ok)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/enable")
    public ResponseEntity<String> enable(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            boolean ok = service.enable(req.get("id").getAsLong());
            return ResponseEntity.ok(encryptResponse(Map.of("success", ok)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/batchDelete")
    public ResponseEntity<String> batchDelete(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            List<Long> ids = new java.util.ArrayList<>();
            req.getAsJsonArray("ids").forEach(e -> ids.add(e.getAsLong()));
            int count = service.batchDelete(ids);
            return ResponseEntity.ok(encryptResponse(Map.of("success", true, "count", count)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/batchDisable")
    public ResponseEntity<String> batchDisable(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            List<Long> ids = new java.util.ArrayList<>();
            req.getAsJsonArray("ids").forEach(e -> ids.add(e.getAsLong()));
            int count = service.batchDisable(ids);
            return ResponseEntity.ok(encryptResponse(Map.of("success", true, "count", count)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    @PostMapping("/batchEnable")
    public ResponseEntity<String> batchEnable(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            if (!checkAuth(req.get("adminKey").getAsString())) {
                return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Unauthorized")));
            }
            List<Long> ids = new java.util.ArrayList<>();
            req.getAsJsonArray("ids").forEach(e -> ids.add(e.getAsLong()));
            int count = service.batchEnable(ids);
            return ResponseEntity.ok(encryptResponse(Map.of("success", true, "count", count)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptResponse(Map.of("success", false, "msg", "Decryption failed")));
        }
    }

    private String encryptResponse(Object obj) {
        try {
            return AesUtil.encrypt(gson.toJson(obj), aesKey);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
