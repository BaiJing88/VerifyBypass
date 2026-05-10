package com.example.verifybypass;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.List;

/**
 * Anti-debug and anti-tampering checks.
 * Detects common debugging tools, agent injection, and tampering attempts.
 */
public class AntiDebug {

    private static final long TIMING_THRESHOLD_NS = 200_000_000L; // 200ms (NetEase environment may have GC pauses)

    public static boolean isDebugged() {
        return getDebugReason() != null;
    }

    /** Returns the name of the triggered check, or null if clean. */
    public static String getDebugReason() {
        if (checkJVMArgs()) return "JVM_ARGS";
        if (checkInstrumentation()) return "INSTRUMENTATION";
        if (checkJDWP()) return "JDWP";
        if (checkTimingAttack()) return "TIMING";
        if (checkDebugPorts()) return "DEBUG_PORT";
        if (checkCommonTools()) return "RE_TOOLS";
        return null;
    }

    private static boolean checkJVMArgs() {
        try {
            RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();
            List<String> args = runtimeMXBean.getInputArguments();
            for (String arg : args) {
                String lower = arg.toLowerCase();
                // NetEase launcher uses its own agents; ignore them
                if (lower.contains("netease")) continue;
                if (lower.contains("-agentlib") ||
                        lower.contains("-javaagent") ||
                        lower.contains("-agentpath") ||
                        lower.contains("-xdebug") ||
                        lower.contains("-xrunjdwp") ||
                        lower.contains("-agentlib:jdwp") ||
                        lower.contains("noverify") ||
                        lower.contains("intellij") ||
                        lower.contains("idea_rt") ||
                        lower.contains("eclipse") ||
                        lower.contains("junit") ||
                        lower.contains("debug")) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static boolean checkInstrumentation() {
        try {
            Class<?> instrClass = Class.forName("java.lang.instrument.Instrumentation");
            if (instrClass != null) {
                StackTraceElement[] stack = Thread.currentThread().getStackTrace();
                for (StackTraceElement e : stack) {
                    String cls = e.getClassName().toLowerCase();
                    if (cls.contains("instrument") || cls.contains("transformer") ||
                            cls.contains("bytebuddy") || cls.contains("asm") ||
                            cls.contains("javassist") || cls.contains("cglib")) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static boolean checkJDWP() {
        try {
            String jdwp = System.getProperty("jdwp");
            if (jdwp != null) return true;
            String transport = System.getProperty("transport");
            if (transport != null && transport.contains("dt_socket")) return true;
            String debugger = System.getProperty("sun.jdwp.listenerAddress");
            if (debugger != null) return true;
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Timing attack: detects debugger single-stepping by measuring execution time
     * of a tight loop. Normal execution is < 1ms; single-stepped execution is > 20ms.
     */
    private static boolean checkTimingAttack() {
        try {
            long t1 = System.nanoTime();
            volatileLoop();
            long t2 = System.nanoTime();
            return (t2 - t1) > TIMING_THRESHOLD_NS;
        } catch (Exception ignored) {}
        return false;
    }

    /** Volatile operations prevent JIT optimization of the loop. */
    private static volatile int volatileSink;

    private static void volatileLoop() {
        int x = 0x5A5A5A5A;
        for (int i = 0; i < 50000; i++) {
            x = Integer.rotateLeft(x, 3) ^ (i * 0x9E3779B9);
        }
        volatileSink = x;
    }

    /**
     * Check if common debugging ports are open (basic heuristic).
     */
    private static boolean checkDebugPorts() {
        try {
            String address = System.getProperty("jdwp.address");
            if (address != null && !address.isEmpty()) return true;
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Detect known reverse engineering tools via classpath/stack inspection.
     */
    private static boolean checkCommonTools() {
        String[] suspicious = {
                "jd.gui", "cfr", "fernflower", "procyon", "bytecodeviewer",
                "recaf", "jbyteedit", "jclasslib", "dirtyjoe", "jdec"
        };
        try {
            String classpath = System.getProperty("java.class.path", "").toLowerCase();
            for (String s : suspicious) {
                if (classpath.contains(s)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void enforce() {
        String reason = getDebugReason();
        if (reason != null) {
            DebugLogger.err("Anti-debug: " + reason + " detected. Disabling mod.");
            VerifyHandler.disableAI();
            throw new SecurityException(reason + " detected");
        }
    }
}
