package com.example.verifybypass;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Enumeration;
import java.util.Timer;
import java.util.TimerTask;

public class LicenseManager {
    private static final Gson GSON = new Gson();

    // AES key is split into two fragments that are XOR-combined at runtime.
    // This prevents static extraction of the key from bytecode.
    private static final byte[] AK1 = new byte[]{
            (byte) 0x1A, (byte) 0x8C, (byte) 0xF3, (byte) 0xE5,
            (byte) 0xB2, (byte) 0xD1, (byte) 0x7A, (byte) 0x22,
            (byte) 0xCF, (byte) 0x88, (byte) 0x11, (byte) 0x4D,
            (byte) 0xA9, (byte) 0x6E, (byte) 0x33, (byte) 0x77
    };
    private static final byte[] AK2 = new byte[]{
            (byte) 0x4C, (byte) 0xCE, (byte) 0xC1, (byte) 0xD5,
            (byte) 0x80, (byte) 0xE5, (byte) 0x3B, (byte) 0x67,
            (byte) 0x9C, (byte) 0xC3, (byte) 0x74, (byte) 0x34,
            (byte) 0x98, (byte) 0x58, (byte) 0x6C, (byte) 0x28
    };

    private static String getAesKey() {
        String cfgKey = OpenSourceConfig.getServerAesKey();
        if (cfgKey != null && !cfgKey.isEmpty()) {
            return cfgKey;
        }
        // Fallback to built-in fragments for backward compatibility
        byte[] key = new byte[16];
        for (int i = 0; i < 16; i++) {
            key[i] = (byte) (AK1[i] ^ AK2[i]);
        }
        return new String(key, StandardCharsets.UTF_8);
    }

    private static final String ALGORITHM = "AES/ECB/PKCS5Padding";
    private static long getHeartbeatInterval() {
        return OpenSourceConfig.getHeartbeatInterval();
    }

    private static File licenseFile;
    private static String serverUrl = buildDefaultUrl();
    private static String savedKey = "";
    private static String savedToken = "";
    private static String savedHwid = "";
    private static String expireTime = "";
    private static boolean verified = false;
    private static Timer heartbeatTimer;

    private static File getLicenseFile() {
        if (licenseFile != null) return licenseFile;
        String cfgPath = OpenSourceConfig.getLicenseFilePath();
        if (cfgPath != null && !cfgPath.isEmpty()) {
            licenseFile = new File(cfgPath);
        } else {
            // 网易环境下 mcDataDir 在构造函数阶段不稳定，固定使用用户主目录确保重启后能加载
            licenseFile = new File(System.getProperty("user.home"), ".verifybypass_license.dat");
        }
        return licenseFile;
    }

    public static void init() {
        // Always init licenseFile first, even if anti-debug triggers
        // NetEase 环境下 mcDataDir 在模组构造函数阶段可能为 null，使用延迟初始化
        DebugLogger.log("License file: " + getLicenseFile().getAbsolutePath());

        loadLicense();
        DebugLogger.log("After loadLicense: verified=" + verified + ", hasToken=" + (savedToken != null && !savedToken.isEmpty()));

        if (verified) {
            if (savedToken == null || savedToken.isEmpty()) {
                DebugLogger.log("Local file claims verified but token is empty. Forcing re-verification.");
                verified = false;
            } else if (isLocalExpired()) {
                DebugLogger.log("Local license expired at " + expireTime + ". Forcing re-verification.");
                verified = false;
            } else {
                DebugLogger.log("Verifying saved token with server...");
                String result = verifyWithServer();
                if (result != null) {
                    DebugLogger.log("Server verification failed: " + result);
                    // 关键修复：网络错误不清空本地许可证，避免网络抖动导致频繁要求重新激活
                    if (result.startsWith("Network error")) {
                        DebugLogger.log("Network error during init verification, keeping local license and starting heartbeat.");
                        startHeartbeat();
                    } else {
                        verified = false;
                        savedToken = "";
                        saveLicense();
                    }
                } else {
                    DebugLogger.log("Server verification passed.");
                    startHeartbeat();
                }
            }
        }
        DebugLogger.log("init() complete. verified=" + verified);
    }

    public static void setServerUrl(String url) {
        if (url != null && !url.isEmpty()) {
            serverUrl = url.replaceAll("/$", "");
        } else {
            serverUrl = buildDefaultUrl();
        }
    }

    /** Build default server URL from config or fallback to localhost. */
    private static String buildDefaultUrl() {
        String cfgUrl = OpenSourceConfig.getServerBaseUrl();
        if (cfgUrl != null && !cfgUrl.isEmpty()) {
            return cfgUrl;
        }
        return "https://localhost:8088";
    }

    public static String getServerUrl() {
        return serverUrl;
    }

    public static boolean isVerified() {
        if (!verified) return false;
        if (savedToken == null || savedToken.isEmpty()) {
            verified = false;
            return false;
        }
        if (isLocalExpired()) {
            verified = false;
            return false;
        }
        return true;
    }

    public static String getSavedKey() {
        return savedKey;
    }

    public static String getExpireTime() {
        return expireTime;
    }

    public static boolean isExpired() {
        return isLocalExpired();
    }

    public static String getHwid() {
        if (!savedHwid.isEmpty()) return savedHwid;
        try {
            StringBuilder macs = new StringBuilder();
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                byte[] hw = ni.getHardwareAddress();
                if (hw != null && hw.length == 6) {
                    for (byte b : hw) macs.append(String.format("%02x", b));
                    break;
                }
            }
            String os = System.getProperty("os.name", "");
            String user = System.getProperty("user.name", "");
            String proc = String.valueOf(Runtime.getRuntime().availableProcessors());
            String raw = (os + "|" + user + "|" + proc + "|" + macs).toLowerCase();
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            savedHwid = Base64.getEncoder().encodeToString(md.digest(raw.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            savedHwid = "UNKNOWN";
        }
        return savedHwid;
    }

    public static String activate(String keyCode) {
        try {
            String hwid = getHwid();
            String jarHash = SignatureUtil.getJarHash();
            JsonObject req = new JsonObject();
            req.addProperty("keyCode", keyCode);
            req.addProperty("hwid", hwid);
            req.addProperty("jarHash", jarHash);
            fillRequestSecurity(req);
            String encrypted = encrypt(req.toString());
            String resp = httpPost(serverUrl + OpenSourceConfig.getEndpointActivate(), "data=" + encode(encrypted));
            if (resp == null || resp.trim().isEmpty()) {
                return "Network error: 服务器返回空响应";
            }
            String decrypted;
            try {
                decrypted = decrypt(resp);
            } catch (Exception e) {
                DebugLogger.err("Activate decrypt failed", e);
                return "Network error: 服务器响应格式异常";
            }
            JsonObject json;
            try {
                json = new JsonParser().parse(decrypted).getAsJsonObject();
            } catch (Exception e) {
                DebugLogger.err("Activate parse failed", e);
                return "Network error: 服务器返回无效数据";
            }
            if (json.has("success") && json.get("success").getAsBoolean()) {
                savedKey = keyCode;
                savedToken = json.get("token").getAsString();
                if (json.has("expire") && !json.get("expire").isJsonNull()) {
                    expireTime = json.get("expire").getAsString();
                }
                verified = true;
                saveLicense();
                startHeartbeat();
                return null;
            } else {
                return json.has("msg") ? json.get("msg").getAsString() : "Activation failed";
            }
        } catch (Throwable e) {
            DebugLogger.err("Activation failed", e);
            return "Network error: " + e.getClass().getSimpleName() + " - " + (e.getMessage() != null ? e.getMessage() : "未知错误");
        }
    }

    private static String verifyWithServer() {
        try {
            String hwid = getHwid();
            String jarHash = SignatureUtil.getJarHash();
            JsonObject req = new JsonObject();
            req.addProperty("token", savedToken);
            req.addProperty("hwid", hwid);
            req.addProperty("jarHash", jarHash);
            fillRequestSecurity(req);
            String encrypted = encrypt(req.toString());
            String resp = httpPost(serverUrl + OpenSourceConfig.getEndpointVerify(), "data=" + encode(encrypted));
            if (resp == null || resp.trim().isEmpty()) {
                return "Network error: 服务器返回空响应";
            }
            String decrypted;
            try {
                decrypted = decrypt(resp);
            } catch (Exception e) {
                DebugLogger.err("Verify decrypt failed", e);
                return "Network error: 服务器响应格式异常";
            }
            JsonObject json;
            try {
                json = new JsonParser().parse(decrypted).getAsJsonObject();
            } catch (Exception e) {
                DebugLogger.err("Verify parse failed", e);
                return "Network error: 服务器返回无效数据";
            }
            if (json.has("success") && json.get("success").getAsBoolean()) {
                if (json.has("expire") && !json.get("expire").isJsonNull()) {
                    expireTime = json.get("expire").getAsString();
                    saveLicense();
                }
                return null;
            } else {
                return json.has("msg") ? json.get("msg").getAsString() : "Verification failed";
            }
        } catch (Throwable e) {
            DebugLogger.err("Server verification failed", e);
            return "Network error: " + e.getClass().getSimpleName() + " - " + (e.getMessage() != null ? e.getMessage() : "未知错误");
        }
    }

    public static void logout() {
        verified = false;
        savedKey = "";
        savedToken = "";
        expireTime = "";
        if (heartbeatTimer != null) heartbeatTimer.cancel();
        if (licenseFile.exists()) licenseFile.delete();
    }

    private static void startHeartbeat() {
        if (heartbeatTimer != null) heartbeatTimer.cancel();
        heartbeatTimer = new Timer("VB-Heartbeat", true);
        heartbeatTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                try {
                    if (!verified || savedToken == null || savedToken.isEmpty()) return;
                    String jarHash = SignatureUtil.getJarHash();
                    JsonObject req = new JsonObject();
                    req.addProperty("token", savedToken);
                    req.addProperty("jarHash", jarHash);
                    fillRequestSecurity(req);
                    String encrypted = encrypt(req.toString());
                    String resp = httpPost(serverUrl + OpenSourceConfig.getEndpointHeartbeat(), "data=" + encode(encrypted));
                    String decrypted = decrypt(resp);
                    JsonObject json = new JsonParser().parse(decrypted).getAsJsonObject();
                    if (json.has("success") && json.get("success").getAsBoolean()) {
                        if (json.has("expire") && !json.get("expire").isJsonNull()) {
                            expireTime = json.get("expire").getAsString();
                            saveLicense();
                        }
                        // Server may request a specific class hash verification
                        if (json.has("requireClassHash") && !json.get("requireClassHash").isJsonNull()) {
                            String requiredClass = json.get("requireClassHash").getAsString();
                            if (!requiredClass.isEmpty()) {
                                sendClassHash(requiredClass);
                            }
                        }
                    } else {
                        String msg = json.has("msg") ? json.get("msg").getAsString() : "";
                        if (msg.contains("Expired") || msg.contains("expired")) {
                            verified = false;
                            DebugLogger.log("Heartbeat: license expired.");
                        }
                    }
                } catch (Exception e) {
                    // ignore network errors, keep running
                }
            }
        }, getHeartbeatInterval(), getHeartbeatInterval());
    }

    /** Fill nonce, timestamp, and class hashes into every request. */
    private static void fillRequestSecurity(JsonObject req) {
        req.addProperty("nonce", java.util.concurrent.ThreadLocalRandom.current().nextLong());
        req.addProperty("timestamp", System.currentTimeMillis());
        try {
            req.addProperty("classHashes", SignatureUtil.getCriticalClassesHash());
        } catch (Exception ignored) {}
    }

    /** Send immediate class hash verification when server requests it. */
    private static void sendClassHash(String className) {
        try {
            String hash = SignatureUtil.getClassHash(className);
            JsonObject req = new JsonObject();
            req.addProperty("token", savedToken);
            req.addProperty("className", className);
            req.addProperty("classHash", hash);
            fillRequestSecurity(req);
            String encrypted = encrypt(req.toString());
            httpPost(serverUrl + OpenSourceConfig.getEndpointCheckClass(), "data=" + encode(encrypted));
        } catch (Exception ignored) {}
    }

    private static boolean isLocalExpired() {
        if (expireTime == null || expireTime.isEmpty()) return false;
        try {
            String t = expireTime.replace(" ", "T");
            java.time.LocalDateTime exp = java.time.LocalDateTime.parse(t);
            return exp.isBefore(java.time.LocalDateTime.now());
        } catch (Exception e) {
            return false;
        }
    }

    private static void loadLicense() {
        File licenseFile = getLicenseFile();
        if (!licenseFile.exists()) return;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(licenseFile), StandardCharsets.UTF_8))) {
            String encrypted = reader.readLine();
            if (encrypted == null || encrypted.isEmpty()) return;
            String json = decrypt(encrypted);
            JsonObject obj = new JsonParser().parse(json).getAsJsonObject();
            savedKey = obj.has("key") ? obj.get("key").getAsString() : "";
            savedToken = obj.has("token") ? obj.get("token").getAsString() : "";
            savedHwid = obj.has("hwid") ? obj.get("hwid").getAsString() : "";
            expireTime = obj.has("expire") ? obj.get("expire").getAsString() : "";
            verified = obj.has("verified") && obj.get("verified").getAsBoolean();
        } catch (Exception e) {
            DebugLogger.err("Failed to load license", e);
        }
    }

    private static void saveLicense() {
        File licenseFile = getLicenseFile();
        try {
            JsonObject obj = new JsonObject();
            obj.addProperty("key", savedKey);
            obj.addProperty("token", savedToken);
            obj.addProperty("hwid", savedHwid);
            obj.addProperty("expire", expireTime);
            obj.addProperty("verified", verified);
            String encrypted = encrypt(obj.toString());
            licenseFile.getParentFile().mkdirs();
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(licenseFile), StandardCharsets.UTF_8))) {
                writer.write(encrypted);
            }
        } catch (Exception e) {
            DebugLogger.err("Failed to save license", e);
        }
    }

    private static final javax.net.ssl.SSLSocketFactory TRUST_ALL_SSL_FACTORY;
    private static final javax.net.ssl.HostnameVerifier TRUST_ALL_HOSTNAME = (hostname, session) -> true;
    static {
        javax.net.ssl.SSLSocketFactory factory = null;
        try {
            javax.net.ssl.SSLContext sc = javax.net.ssl.SSLContext.getInstance("TLSv1.2");
            sc.init(null, new javax.net.ssl.TrustManager[]{new javax.net.ssl.X509TrustManager() {
                public java.security.cert.X509Certificate[] getAcceptedIssuers() { return null; }
                public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
                public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {}
            }}, new java.security.SecureRandom());
            factory = sc.getSocketFactory();
        } catch (Exception e) { DebugLogger.err("SSL init failed", e); }
        TRUST_ALL_SSL_FACTORY = factory;
    }

    public static String httpPost(String urlStr, String body) throws Exception {
        // Force HTTPS to prevent MITM and ensure secure communication
        if (urlStr != null && urlStr.startsWith("http://")) {
            urlStr = urlStr.replace("http://", "https://");
        }
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection(java.net.Proxy.NO_PROXY);
        if (conn instanceof javax.net.ssl.HttpsURLConnection && TRUST_ALL_SSL_FACTORY != null) {
            javax.net.ssl.HttpsURLConnection httpsConn = (javax.net.ssl.HttpsURLConnection) conn;
            httpsConn.setSSLSocketFactory(TRUST_ALL_SSL_FACTORY);
            httpsConn.setHostnameVerifier(TRUST_ALL_HOSTNAME);
        }
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(OpenSourceConfig.getServerConnectTimeout());
        conn.setReadTimeout(OpenSourceConfig.getServerReadTimeout());
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }
        int code;
        try {
            code = conn.getResponseCode();
        } catch (IOException e) {
            conn.disconnect();
            throw e;
        }
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        if (is == null) {
            conn.disconnect();
            throw new IOException("HTTP " + code + " (服务器无响应体)");
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static String encode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    public static String encrypt(String data) throws Exception {
        SecretKeySpec spec = new SecretKeySpec(getAesKey().getBytes(StandardCharsets.UTF_8), "AES");
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, spec);
        return Base64.getEncoder().encodeToString(cipher.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    public static String decrypt(String data) throws Exception {
        SecretKeySpec spec = new SecretKeySpec(getAesKey().getBytes(StandardCharsets.UTF_8), "AES");
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, spec);
        return new String(cipher.doFinal(Base64.getDecoder().decode(data)), StandardCharsets.UTF_8);
    }
}
