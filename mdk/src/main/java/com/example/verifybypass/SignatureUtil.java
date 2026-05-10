package com.example.verifybypass;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Computes hash of the mod JAR and critical classes for tamper detection.
 */
public class SignatureUtil {

    private static String cachedHash = null;

    /**
     * Returns SHA-256 hash of the entire JAR file (for backward compatibility).
     */
    public static String getJarHash() {
        if (cachedHash != null) return cachedHash;
        try {
            File jarFile = getModJarFile();
            if (jarFile == null || !jarFile.exists()) {
                return "UNKNOWN";
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (FileInputStream fis = new FileInputStream(jarFile)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = fis.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            cachedHash = bytesToHex(digest.digest());
            return cachedHash;
        } catch (Exception e) {
            DebugLogger.err("getJarHash failed", e);
            return "UNKNOWN";
        }
    }

    /**
     * Computes SHA-256 hash of a specific class file inside the JAR.
     * This is harder to bypass than the full-JAR hash because an attacker
     * must patch both the class AND the hash-computation logic.
     */
    public static String getClassHash(String className) {
        try {
            File jarFile = getModJarFile();
            if (jarFile == null || !jarFile.exists()) return "UNKNOWN";

            String entryName = className.replace('.', '/') + ".class";
            try (JarFile jf = new JarFile(jarFile)) {
                JarEntry entry = jf.getJarEntry(entryName);
                if (entry == null) return "UNKNOWN";

                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream is = jf.getInputStream(entry)) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        digest.update(buffer, 0, read);
                    }
                }
                return bytesToHex(digest.digest());
            }
        } catch (Exception e) {
            DebugLogger.err("getClassHash failed for " + className, e);
            return "UNKNOWN";
        }
    }

    /**
     * Compute combined hash of multiple critical classes.
     * Format: class1=hash1;class2=hash2;...
     */
    public static String getCriticalClassesHash() {
        String[] criticalClasses = {
                "com.example.verifybypass.LicenseManager",
                "com.example.verifybypass.VerifyBypassMod",
                "com.example.verifybypass.AntiDebug"
        };
        StringBuilder sb = new StringBuilder();
        for (String cls : criticalClasses) {
            if (sb.length() > 0) sb.append(';');
            sb.append(cls).append('=').append(getClassHash(cls));
        }
        return sb.toString();
    }

    private static File getModJarFile() {
        try {
            java.security.CodeSource codeSource = SignatureUtil.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                return new File(codeSource.getLocation().toURI());
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
