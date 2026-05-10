package com.example.verifybypass;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Detects common method hooking, bytecode instrumentation, and proxy tampering.
 * Works on both standard Forge and NetEase environments.
 */
public class AntiHook {

    private static final List<String> SUSPICIOUS_PACKAGES = Arrays.asList(
            "de.robv.android.xposed",
            "com.saurik.substrate",
            "frida",
            "com.android.tools",
            "org.jacoco",          // code coverage agent
            "com.intellij.rt",     // IntelliJ agent
            "net.bytebuddy",
            "org.aspectj",
            "javassist"
    );

    private static final List<String> SUSPICIOUS_PROPS = Arrays.asList(
            "sun.java.command",
            "java.class.path"
    );

    public static boolean isHooked() {
        return checkClassPath()
                || checkStackTrace()
                || checkMethodIntegrity()
                || checkInstrumentation();
    }

    /** Check if suspicious libraries are present in classpath or stack. */
    private static boolean checkClassPath() {
        try {
            String cp = System.getProperty("java.class.path", "").toLowerCase();
            for (String pkg : SUSPICIOUS_PACKAGES) {
                if (cp.contains(pkg.toLowerCase())) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /** Inspect stack trace for known hook frameworks. */
    private static boolean checkStackTrace() {
        try {
            for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                String cls = e.getClassName().toLowerCase();
                // NetEase launcher uses legitimate instrumentation; ignore it
                if (cls.startsWith("com.netease.")) continue;
                for (String pkg : SUSPICIOUS_PACKAGES) {
                    if (cls.contains(pkg.toLowerCase())) return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Verify that critical methods belong to their expected declaring classes.
     * If a method is hooked/proxied, getDeclaringClass() may return a different class
     * (e.g., a CGLIB proxy or Xposed bridge).
     */
    private static boolean checkMethodIntegrity() {
        try {
            Method m1 = LicenseManager.class.getMethod("isVerified");
            if (!m1.getDeclaringClass().equals(LicenseManager.class)) return true;

            Method m2 = VerifyHandler.class.getMethod("isAIEnabled");
            if (!m2.getDeclaringClass().equals(VerifyHandler.class)) return true;
        } catch (NoSuchMethodException e) {
            // Method missing = tampered
            return true;
        } catch (Exception ignored) {}
        return false;
    }

    /** Try to detect if an instrumentation agent is active.
     *  NetEase launcher uses legitimate instrumentation; we only flag
     *  known malicious frameworks (Xposed, Frida, ByteBuddy agents, etc.). */
    private static boolean checkInstrumentation() {
        try {
            Class<?> instr = Class.forName("java.lang.instrument.Instrumentation");
            if (instr != null) {
                String[] markers = {"transformer", "classfile", "retransform"};
                for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                    String cls = e.getClassName().toLowerCase();
                    // Ignore NetEase's own instrumentation
                    if (cls.startsWith("com.netease.")) continue;
                    for (String m : markers) {
                        if (cls.contains(m)) return true;
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void enforce() {
        if (isHooked()) {
            DebugLogger.err("AntiHook: Hooking/instrumentation detected. Disabling mod.");
            VerifyHandler.disableAI();
            throw new SecurityException("Hooking detected");
        }
    }
}
