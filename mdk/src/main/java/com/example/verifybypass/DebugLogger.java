package com.example.verifybypass;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Conditional debug logging. log() is silent in production.
 * err() always goes to Forge logs so we can diagnose issues.
 */
public final class DebugLogger {
    private static final Logger LOGGER = LogManager.getLogger("VerifyBypass");
    private static final boolean ENABLED = Boolean.getBoolean("vb.debug");

    public static void log(String msg) {
        if (ENABLED) {
            LOGGER.info("[VB] " + msg);
        }
    }

    public static void log(String msg, Throwable t) {
        if (ENABLED) {
            LOGGER.info("[VB] " + msg, t);
        }
    }

    public static void err(String msg) {
        LOGGER.error("[VB] " + msg);
    }

    public static void err(String msg, Throwable t) {
        LOGGER.error("[VB] " + msg, t);
    }
}
