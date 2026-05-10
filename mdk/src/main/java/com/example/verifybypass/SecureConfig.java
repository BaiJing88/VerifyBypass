package com.example.verifybypass;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Runtime string decryption for model API keys and URLs.
 * Uses multi-fragment XOR with runtime combination to increase static analysis difficulty.
 * Allatori string encryption will protect the fragment constants in bytecode.
 */
public class SecureConfig {
    /** Fragment A - meaningless bytes that combine with Fragment B to produce the real key. */
    private static final byte[] FRAG_A = new byte[]{
            (byte) 0x42, (byte) 0x13, (byte) 0xAC, (byte) 0xF0,
            (byte) 0x99, (byte) 0x77, (byte) 0xCD, (byte) 0xE2,
            (byte) 0x50, (byte) 0x0A, (byte) 0xAA, (byte) 0x55,
            (byte) 0xBB, (byte) 0x11, (byte) 0xEE, (byte) 0x33
    };

    /** Fragment B - combines with Fragment A at runtime to derive the XOR key. */
    private static final byte[] FRAG_B = new byte[]{
            (byte) 0x9C, (byte) 0xBE, (byte) 0x12, (byte) 0x1F,
            (byte) 0x53, (byte) 0x89, (byte) 0x77, (byte) 0x5C,
            (byte) 0x43, (byte) 0x3D, (byte) 0x6A, (byte) 0x8B,
            (byte) 0x41, (byte) 0xDF, (byte) 0x5E, (byte) 0x3F
    };

    /**
     * Derive the actual XOR key at runtime by combining fragments.
     * In open-source builds, reads fragments from OpenSourceConfig if available.
     */
    private static byte[] deriveKey() {
        String cfgA = OpenSourceConfig.getSecureFragA();
        String cfgB = OpenSourceConfig.getSecureFragB();
        if (cfgA != null && !cfgA.isEmpty() && cfgB != null && !cfgB.isEmpty()) {
            try {
                byte[] a = Base64.getDecoder().decode(cfgA);
                byte[] b = Base64.getDecoder().decode(cfgB);
                if (a.length >= 16 && b.length >= 16) {
                    byte[] key = new byte[16];
                    for (int i = 0; i < 16; i++) {
                        key[i] = (byte) (a[i] ^ b[i]);
                    }
                    return key;
                }
            } catch (Exception e) {
                DebugLogger.err("SecureConfig: failed to decode config fragments, falling back to built-in", e);
            }
        }
        byte[] key = new byte[16];
        for (int i = 0; i < 16; i++) {
            key[i] = (byte) (FRAG_A[i] ^ FRAG_B[i]);
        }
        return key;
    }

    /**
     * Decrypt a Base64-encoded XOR-obfuscated string.
     * Build-time encryption: Base64.encode(xor(plaintext.getBytes(), deriveKey()))
     */
    public static String decrypt(String encryptedBase64) {
        try {
            byte[] key = deriveKey();
            byte[] data = Base64.getDecoder().decode(encryptedBase64);
            byte[] out = new byte[data.length];
            for (int i = 0; i < data.length; i++) {
                out[i] = (byte) (data[i] ^ key[i % key.length]);
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // If decryption fails, assume plaintext (backward compatibility)
            return encryptedBase64;
        }
    }

    /**
     * Encrypt a plaintext string (for build-time use).
     */
    public static String encrypt(String plaintext) {
        byte[] key = deriveKey();
        byte[] data = plaintext.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            out[i] = (byte) (data[i] ^ key[i % key.length]);
        }
        return Base64.getEncoder().encodeToString(out);
    }
}
