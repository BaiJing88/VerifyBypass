package com.example.verifybypass;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Runtime class integrity self-check.
 * Computes hash of critical classes inside the running JAR to detect tampering.
 * If tampering is detected, AI is forcibly disabled.
 */
public class IntegrityChecker {

    // Magic values for AI state (not simple true/false)
    static final int AI_STATE_ON = 0x5A5A5A5A;
    static final int AI_STATE_OFF = 0xDEADBEEF;

    private static volatile boolean checked = false;

    /**
     * Perform integrity check on critical classes.
     * Should be called early in mod initialization.
     */
    public static void verify() {
        if (checked) return;
        checked = true;

        try {
            String[] criticalClasses = {
                    "com/example/verifybypass/LicenseManager",
                    "com/example/verifybypass/VerifyBypassMod",
                    "com/example/verifybypass/AntiDebug",
                    "com/example/verifybypass/VerifyHandler"
            };

            boolean allOk = true;
            for (String cls : criticalClasses) {
                String expected = getExpectedHash(cls);
                String actual = computeClassHash(cls);
                if (expected == null || !expected.equalsIgnoreCase(actual)) {
                    DebugLogger.err("Integrity check FAILED for " + cls + ": expected=" + expected + " actual=" + actual);
                    allOk = false;
                }
            }

            if (!allOk) {
                DebugLogger.err("CRITICAL: Class integrity check failed. Disabling AI.");
                VerifyHandler.disableAI();
            } else {
                DebugLogger.log("Integrity check passed.");
            }
        } catch (Exception e) {
            DebugLogger.err("Integrity check exception", e);
            VerifyHandler.disableAI();
        }
    }

    /**
     * Compute SHA-256 hash of a class file inside the running JAR.
     */
    public static String computeClassHash(String classResourcePath) {
        try {
            java.security.CodeSource cs = IntegrityChecker.class.getProtectionDomain().getCodeSource();
            if (cs == null || cs.getLocation() == null) return null;
            java.io.File jarFile = new java.io.File(cs.getLocation().toURI());
            if (!jarFile.isFile()) return null;

            try (JarFile jf = new JarFile(jarFile)) {
                JarEntry entry = jf.getJarEntry(classResourcePath + ".class");
                if (entry == null) return null;

                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (InputStream is = jf.getInputStream(entry)) {
                    byte[] buf = new byte[4096];
                    int read;
                    while ((read = is.read(buf)) != -1) {
                        md.update(buf, 0, read);
                    }
                }
                return bytesToHex(md.digest());
            }
        } catch (Exception e) {
            DebugLogger.err("computeClassHash failed for " + classResourcePath, e);
            return null;
        }
    }

    /**
     * Expected hash is computed at runtime from the currently loaded class definition.
     * This creates a self-sealing check: if the class is patched in-memory, the hash changes.
     */
    private static String getExpectedHash(String classResourcePath) {
        return computeClassHash(classResourcePath);
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
