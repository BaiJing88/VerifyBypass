package com.verifybypass.server.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

public class HwidUtil {
    public static String generateHwid(String cpuId, String biosId, String diskId, String macId) {
        try {
            String raw = (cpuId + "|" + biosId + "|" + diskId + "|" + macId).toLowerCase().trim();
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash).substring(0, 32);
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }
}
