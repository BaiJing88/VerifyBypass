package com.verifybypass.server.controller;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.verifybypass.server.entity.License;
import com.verifybypass.server.repository.LicenseRepository;
import com.verifybypass.server.util.AesUtil;
import com.verifybypass.server.util.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@RestController
@RequestMapping("/api/client")
public class ClientController {
    private final LicenseRepository repo;
    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, new JsonSerializer<LocalDateTime>() {
                @Override
                public JsonPrimitive serialize(LocalDateTime src, Type typeOfSrc, JsonSerializationContext context) {
                    return new JsonPrimitive(src.toString());
                }
            })
            .create();

    @Value("${verifybypass.jwt-secret}")
    private String jwtSecret;

    @Value("${verifybypass.aes-key}")
    private String aesKey;

    // Replay protection: cache recent nonces for 10 minutes
    private final ConcurrentHashMap<Long, Long> nonceCache = new ConcurrentHashMap<>();
    private static final long NONCE_TTL_MS = 10 * 60 * 1000;
    private static final long TIMESTAMP_WINDOW_MS = 5 * 60 * 1000;

    public ClientController(LicenseRepository repo) {
        this.repo = repo;
    }

    @PostMapping("/activate")
    public ResponseEntity<?> activate(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            String keyCode = req.get("keyCode").getAsString();
            String hwid = req.get("hwid").getAsString();
            String jarHash = req.has("jarHash") ? req.get("jarHash").getAsString() : "";
            String classHashes = req.has("classHashes") ? req.get("classHashes").getAsString() : "";
            if (!validateSecurity(req)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Security validation failed")));
            }
            return doActivate(keyCode, hwid, jarHash, classHashes);
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Decryption error")));
        }
    }

    private ResponseEntity<?> doActivate(String keyCode, String hwid, String jarHash, String classHashes) {
        Optional<License> opt = repo.findByKeyCode(keyCode);
        if (opt.isEmpty()) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid key")));
        }
        License lic = opt.get();

        if ("DISABLED".equals(lic.getStatus())) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Key disabled")));
        }
        if ("EXPIRED".equals(lic.getStatus())) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Key expired")));
        }

        // First use: bind HWID, client hash, and class hashes
        if (lic.getFirstUseTime() == null) {
            lic.setFirstUseTime(LocalDateTime.now());
            lic.setBindHwid(hwid);
            lic.setClientHash(jarHash);
            lic.setClassHashes(classHashes);
            lic.setExpireTime(LocalDateTime.now().plusDays(lic.getDays()));
            lic.setStatus("ACTIVE");
            repo.save(lic);
        }

        // Check HWID match (allow same HWID multi-instance)
        if (!hwid.equals(lic.getBindHwid())) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "HWID mismatch")));
        }

        // Check client hash (tamper detection)
        if (lic.getClientHash() != null && !lic.getClientHash().equals(jarHash)) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Client hash mismatch")));
        }

        // Check class hashes (critical class tamper detection)
        if (lic.getClassHashes() != null && !lic.getClassHashes().isEmpty()
                && classHashes != null && !classHashes.isEmpty()
                && !lic.getClassHashes().equals(classHashes)) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Class integrity mismatch")));
        }

        // Check expiration
        if (lic.getExpireTime() != null && lic.getExpireTime().isBefore(LocalDateTime.now())) {
            lic.setStatus("EXPIRED");
            repo.save(lic);
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Key expired")));
        }

        String token = JwtUtil.generateToken(keyCode, hwid, jwtSecret);
        Map<String, Object> resp = buildSuccessResponse(lic);
        resp.put("token", token);
        return ResponseEntity.ok(encryptedResponse(resp));
    }

    @PostMapping("/heartbeat")
    public ResponseEntity<?> heartbeat(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            String token = req.get("token").getAsString();
            String jarHash = req.has("jarHash") ? req.get("jarHash").getAsString() : "";
            String classHashes = req.has("classHashes") ? req.get("classHashes").getAsString() : "";
            if (!validateSecurity(req)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Security validation failed")));
            }
            return doHeartbeat(token, jarHash, classHashes);
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Decryption error")));
        }
    }

    private ResponseEntity<?> doHeartbeat(String token, String jarHash, String classHashes) {
        try {
            var claims = JwtUtil.parseToken(token, jwtSecret);
            String keyCode = claims.getSubject();
            String hwid = claims.get("hwid", String.class);

            Optional<License> opt = repo.findByKeyCode(keyCode);
            if (opt.isEmpty()) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
            }
            License lic = opt.get();
            if (!hwid.equals(lic.getBindHwid())) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "HWID mismatch")));
            }
            if (lic.getClientHash() != null && !lic.getClientHash().equals(jarHash)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Client hash mismatch")));
            }
            // Check class hashes
            if (lic.getClassHashes() != null && !lic.getClassHashes().isEmpty()
                    && classHashes != null && !classHashes.isEmpty()
                    && !lic.getClassHashes().equals(classHashes)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Class integrity mismatch")));
            }
            if (lic.getExpireTime() != null && lic.getExpireTime().isBefore(LocalDateTime.now())) {
                lic.setStatus("EXPIRED");
                repo.save(lic);
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Expired")));
            }

            lic.setLastHeartbeat(LocalDateTime.now());
            repo.save(lic);

            Map<String, Object> resp = buildSuccessResponse(lic);
            // Randomly request a specific class hash verification (~30% chance)
            if (ThreadLocalRandom.current().nextInt(10) < 3) {
                String[] classes = {"com.example.verifybypass.LicenseManager", "com.example.verifybypass.VerifyBypassMod"};
                resp.put("requireClassHash", classes[ThreadLocalRandom.current().nextInt(classes.length)]);
            }
            return ResponseEntity.ok(encryptedResponse(resp));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
        }
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verify(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            String token = req.get("token").getAsString();
            String hwid = req.get("hwid").getAsString();
            String jarHash = req.has("jarHash") ? req.get("jarHash").getAsString() : "";
            String classHashes = req.has("classHashes") ? req.get("classHashes").getAsString() : "";
            if (!validateSecurity(req)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Security validation failed")));
            }
            return doVerify(token, hwid, jarHash, classHashes);
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Decryption error")));
        }
    }

    private ResponseEntity<?> doVerify(String token, String hwid, String jarHash, String classHashes) {
        try {
            var claims = JwtUtil.parseToken(token, jwtSecret);
            String keyCode = claims.getSubject();
            String tokenHwid = claims.get("hwid", String.class);

            if (!hwid.equals(tokenHwid)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "HWID mismatch")));
            }

            Optional<License> opt = repo.findByKeyCode(keyCode);
            if (opt.isEmpty()) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
            }
            License lic = opt.get();
            if (!hwid.equals(lic.getBindHwid())) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "HWID mismatch")));
            }
            if (lic.getClientHash() != null && !lic.getClientHash().equals(jarHash)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Client hash mismatch")));
            }
            if (lic.getClassHashes() != null && !lic.getClassHashes().isEmpty()
                    && classHashes != null && !classHashes.isEmpty()
                    && !lic.getClassHashes().equals(classHashes)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Class integrity mismatch")));
            }
            if ("DISABLED".equals(lic.getStatus())) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Key disabled")));
            }
            if (lic.getExpireTime() != null && lic.getExpireTime().isBefore(LocalDateTime.now())) {
                lic.setStatus("EXPIRED");
                repo.save(lic);
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Key expired")));
            }
            return ResponseEntity.ok(encryptedResponse(buildSuccessResponse(lic)));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
        }
    }

    @PostMapping("/checkclass")
    public ResponseEntity<?> checkClass(@RequestParam String data) {
        try {
            String json = AesUtil.decrypt(data, aesKey);
            JsonObject req = JsonParser.parseString(json).getAsJsonObject();
            String token = req.get("token").getAsString();
            String className = req.get("className").getAsString();
            String classHash = req.get("classHash").getAsString();
            if (!validateSecurity(req)) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Security validation failed")));
            }
            return doCheckClass(token, className, classHash);
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Decryption error")));
        }
    }

    private ResponseEntity<?> doCheckClass(String token, String className, String classHash) {
        try {
            var claims = JwtUtil.parseToken(token, jwtSecret);
            String keyCode = claims.getSubject();
            String hwid = claims.get("hwid", String.class);

            Optional<License> opt = repo.findByKeyCode(keyCode);
            if (opt.isEmpty()) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
            }
            License lic = opt.get();
            if (!hwid.equals(lic.getBindHwid())) {
                return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "HWID mismatch")));
            }
            // Store the reported class hash as part of classHashes for future comparison
            String stored = lic.getClassHashes() != null ? lic.getClassHashes() : "";
            String entry = className + "=" + classHash;
            if (!stored.contains(className + "=")) {
                stored = stored.isEmpty() ? entry : stored + ";" + entry;
            } else {
                stored = stored.replaceAll(className + "=[^;]*", entry);
            }
            lic.setClassHashes(stored);
            repo.save(lic);
            return ResponseEntity.ok(encryptedResponse(Map.of("success", true, "msg", "Class hash recorded")));
        } catch (Exception e) {
            return ResponseEntity.ok(encryptedResponse(Map.of("success", false, "msg", "Invalid token")));
        }
    }

    /**
     * Validate nonce (replay protection) and timestamp (prevent delayed replay).
     */
    private boolean validateSecurity(JsonObject req) {
        try {
            // Timestamp validation
            if (req.has("timestamp")) {
                long ts = req.get("timestamp").getAsLong();
                long now = System.currentTimeMillis();
                if (Math.abs(now - ts) > TIMESTAMP_WINDOW_MS) {
                    return false;
                }
            }
            // Nonce validation (basic replay protection)
            if (req.has("nonce")) {
                long nonce = req.get("nonce").getAsLong();
                long now = System.currentTimeMillis();
                Long existing = nonceCache.putIfAbsent(nonce, now);
                if (existing != null) {
                    return false;
                }
                // Cleanup old nonces
                nonceCache.entrySet().removeIf(e -> (now - e.getValue()) > NONCE_TTL_MS);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, Object> buildSuccessResponse(License lic) {
        Map<String, Object> resp = new HashMap<>();
        resp.put("success", true);
        resp.put("serverTime", System.currentTimeMillis());
        LocalDateTime expire = lic.getExpireTime();
        resp.put("expire", expire != null ? expire.toString() : null);
        if (expire != null) {
            LocalDateTime now = LocalDateTime.now();
            long hoursLeft = ChronoUnit.HOURS.between(now, expire);
            long daysLeft = ChronoUnit.DAYS.between(now, expire);
            if (hoursLeft < 0) hoursLeft = 0;
            if (daysLeft < 0) daysLeft = 0;
            resp.put("daysLeft", daysLeft);
            resp.put("hoursLeft", hoursLeft);
        }
        return resp;
    }

    private String encryptedResponse(Map<String, Object> map) {
        try {
            return AesUtil.encrypt(gson.toJson(map), aesKey);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
