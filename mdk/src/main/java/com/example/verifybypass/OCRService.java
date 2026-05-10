package com.example.verifybypass;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import javax.net.ssl.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

public class OCRService {

    private static final AtomicInteger keyCounter = new AtomicInteger(0);
    private static final SSLSocketFactory BLIND_SSL_FACTORY;
    private static final HostnameVerifier BLIND_HOSTNAME_VERIFIER = (hostname, session) -> true;

    static {
        SSLSocketFactory factory = null;
        try {
            SSLContext sc = SSLContext.getInstance("TLSv1.2");
            sc.init(null, new TrustManager[]{new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return null; }
                public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            }}, new java.security.SecureRandom());
            factory = sc.getSocketFactory();
        } catch (Exception e) {
            DebugLogger.err("OCR exception", e);
        }
        BLIND_SSL_FACTORY = factory;
    }

    public static void recognize(BufferedImage image, BiConsumer<String, Integer> callback) {
        new Thread(() -> {
            try {
                ModelConfig model = ModelManager.getActiveModel();
                if (model == null) {
                    sendChat("\u00a7c[VerifyBypass] No active model configured");
                    callback.accept(null, 0);
                    return;
                }
                String result;
                int tokens;
                if (model.format.equalsIgnoreCase("openai")) {
                    result = recognizeOpenAI(image, model);
                    tokens = 0;
                } else {
                    result = recognizePaddleOCR(image, model);
                    tokens = 0;
                }
                callback.accept(result, tokens);
            } catch (Exception e) {
                sendChat("\u00a7c[VerifyBypass] OCR failed: " + e.getMessage());
                DebugLogger.err("OCR exception", e);
                callback.accept(null, 0);
            }
        }, "VerifyBypass-OCR").start();
    }

    private static String recognizeOpenAI(BufferedImage image, ModelConfig model) throws Exception {
        String apiUrl = SecureConfig.decrypt(model.url);
        if (apiUrl != null && apiUrl.startsWith("http://")) {
            apiUrl = apiUrl.replaceFirst("http://", "https://");
        }

        // Build ordered key list: primary (rotating), secondary, fallback (key3)
        String[] keys = new String[3];
        keys[0] = ((keyCounter.getAndIncrement() & 1) == 1 && model.key2 != null) ? model.key2 : model.key;
        keys[1] = (keys[0] == model.key2 || (model.key2 != null && keys[0].equals(model.key2))) ? model.key : model.key2;
        keys[2] = model.key3;

        String lastError = null;
        for (int i = 0; i < keys.length; i++) {
            String rawKey = keys[i];
            if (rawKey == null) continue;
            try {
                return recognizeOpenAIWithKey(image, model, apiUrl, rawKey);
            } catch (Exception e) {
                lastError = e.getMessage();
                DebugLogger.log("[VerifyBypass] OCR attempt " + (i + 1) + " failed: " + lastError);
            }
        }
        throw new IOException("All OCR keys exhausted. Last error: " + lastError);
    }

    private static String recognizeOpenAIWithKey(BufferedImage image, ModelConfig model, String apiUrl, String rawKey) throws Exception {
        String apiKey = SecureConfig.decrypt(rawKey);

        int canvasW = OpenSourceConfig.getOcrCanvasWidth();
        int canvasH = OpenSourceConfig.getOcrCanvasHeight();
        BufferedImage canvas = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, canvasW, canvasH);
        int x = (canvasW - image.getWidth()) / 2;
        int y = (canvasH - image.getHeight()) / 2;
        g.drawImage(image, x, y, null);
        g.dispose();

        String base64Image = imageToBase64PNG(canvas);
        URL url = new URL(apiUrl);
        HttpURLConnection conn = createConnection(url);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setDoOutput(true);
        conn.setConnectTimeout(OpenSourceConfig.getOcrConnectTimeout());
        conn.setReadTimeout(OpenSourceConfig.getOcrReadTimeout());

        JsonObject payload = new JsonObject();
        payload.addProperty("model", model.model != null ? model.model : OpenSourceConfig.getOcrDefaultModel());
        payload.addProperty("max_tokens", OpenSourceConfig.getOcrMaxTokens());

        JsonArray messages = new JsonArray();
        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");

        JsonArray content = new JsonArray();
        JsonObject imagePart = new JsonObject();
        imagePart.addProperty("type", "image_url");
        JsonObject imageUrl = new JsonObject();
        imageUrl.addProperty("url", "data:image/png;base64," + base64Image);
        imagePart.add("image_url", imageUrl);
        content.add(imagePart);

        JsonObject textPart = new JsonObject();
        textPart.addProperty("type", "text");
        textPart.addProperty("text", OpenSourceConfig.getOcrPrompt());
        content.add(textPart);

        userMsg.add("content", content);
        messages.add(userMsg);
        payload.add("messages", messages);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }

        int responseCode = conn.getResponseCode();
        InputStream is = (responseCode >= 200 && responseCode < 300)
                ? conn.getInputStream()
                : conn.getErrorStream();
        BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            response.append(line).append("\n");
        }
        reader.close();

        if (responseCode < 200 || responseCode >= 300) {
            throw new IOException("API Error " + responseCode + ": " + response.toString().trim());
        }

        StringBuilder fullText = new StringBuilder();
        String respStr = response.toString();
        if (respStr.contains("data: ")) {
            for (String l : respStr.split("\n")) {
                if (l.startsWith("data: ")) {
                    String data = l.substring(6);
                    if ("[DONE]".equals(data)) continue;
                    try {
                        JsonObject chunk = new JsonParser().parse(data).getAsJsonObject();
                        JsonArray choices = chunk.getAsJsonArray("choices");
                        if (choices != null && choices.size() > 0) {
                            JsonObject choice = choices.get(0).getAsJsonObject();
                            JsonObject delta = choice.getAsJsonObject("delta");
                            if (delta != null && delta.has("content")) {
                                fullText.append(delta.get("content").getAsString());
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }
        } else {
            fullText.append(respStr);
        }

        String text = fullText.toString().trim();
        if (text.startsWith("{")) {
            try {
                JsonObject root = new JsonParser().parse(text).getAsJsonObject();
                JsonArray choices = root.getAsJsonArray("choices");
                if (choices != null && choices.size() > 0) {
                    JsonObject choice = choices.get(0).getAsJsonObject();
                    JsonObject message = choice.getAsJsonObject("message");
                    if (message != null && message.has("content")) {
                        text = message.get("content").getAsString().trim();
                    }
                }
            } catch (Exception ignored) {}
        }
        return text;
    }

    private static String recognizePaddleOCR(BufferedImage image, ModelConfig model) throws Exception {
        String apiUrl = SecureConfig.decrypt(model.url);
        if (apiUrl != null && apiUrl.startsWith("http://")) {
            apiUrl = apiUrl.replaceFirst("http://", "https://");
        }
        String rawKey = ((keyCounter.getAndIncrement() & 1) == 1 && model.key2 != null) ? model.key2 : model.key;
        String apiKey = SecureConfig.decrypt(rawKey);

        int ocrW = OpenSourceConfig.getOcrCanvasWidth();
        int ocrH = OpenSourceConfig.getOcrCanvasHeight();
        BufferedImage scaled = new BufferedImage(ocrW, ocrH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(image, 0, 0, ocrW, ocrH, null);
        g.dispose();

        String base64 = imageToBase64(scaled);
        URL url = new URL(apiUrl);
        HttpURLConnection conn = createConnection(url);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        if (apiKey != null && !apiKey.isEmpty()) {
            conn.setRequestProperty("Authorization", "token " + apiKey);
        }
        conn.setDoOutput(true);
        conn.setConnectTimeout(OpenSourceConfig.getOcrConnectTimeout());
        conn.setReadTimeout(OpenSourceConfig.getOcrReadTimeout());

        JsonObject payload = new JsonObject();
        payload.addProperty("file", base64);
        payload.addProperty("fileType", 1);
        payload.addProperty("useDocOrientationClassify", false);
        payload.addProperty("useDocUnwarping", false);
        payload.addProperty("useChartRecognition", false);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }

        int responseCode = conn.getResponseCode();
        InputStream is = (responseCode >= 200 && responseCode < 300)
                ? conn.getInputStream()
                : conn.getErrorStream();
        BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            response.append(line);
        }
        reader.close();

        if (responseCode < 200 || responseCode >= 300) {
            throw new IOException("PaddleOCR API Error " + responseCode + ": " + response);
        }

        JsonObject root = new JsonParser().parse(response.toString()).getAsJsonObject();
        JsonObject resultObj = root.getAsJsonObject("result");
        if (resultObj == null) throw new IOException("No result");
        JsonArray layoutParsingResults = resultObj.getAsJsonArray("layoutParsingResults");
        if (layoutParsingResults == null || layoutParsingResults.size() == 0) {
            throw new IOException("Empty result");
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < layoutParsingResults.size(); i++) {
            JsonObject item = layoutParsingResults.get(i).getAsJsonObject();
            JsonObject markdown = item.getAsJsonObject("markdown");
            if (markdown != null && markdown.has("text")) {
                sb.append(markdown.get("text").getAsString());
            }
        }
        String text = sb.toString().trim().replaceAll("\\s+", "");
        if (text.length() != 6) {
            throw new IOException("Result length=" + text.length() + ", expected 6, text='" + text + "'");
        }
        return text.substring(0, 2) + "/" + text.substring(2, 4) + "/" + text.substring(4, 6);
    }

    public static boolean isDeepSeekOCR(ModelConfig model) {
        if (model == null) return false;
        return model.name != null && model.name.toLowerCase().contains("deepseek");
    }

    private static HttpURLConnection createConnection(URL url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection(java.net.Proxy.NO_PROXY);
        if (conn instanceof HttpsURLConnection && BLIND_SSL_FACTORY != null) {
            HttpsURLConnection httpsConn = (HttpsURLConnection) conn;
            httpsConn.setSSLSocketFactory(BLIND_SSL_FACTORY);
            httpsConn.setHostnameVerifier(BLIND_HOSTNAME_VERIFIER);
        }
        return conn;
    }

    private static void sendChat(String msg) {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.player != null) {
                mc.player.sendMessage(new net.minecraft.util.text.TextComponentString(msg));
            }
        } catch (Exception ignored) {}
    }

    private static String imageToBase64(BufferedImage image) throws IOException {
        if (image.getColorModel().hasAlpha()) {
            BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(image, 0, 0, null);
            image = rgb;
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "JPEG", baos);
        return Base64.getEncoder().encodeToString(baos.toByteArray());
    }

    private static String imageToBase64PNG(BufferedImage image) throws IOException {
        if (image.getColorModel().hasAlpha()) {
            BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(image, 0, 0, null);
            image = rgb;
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos);
        return Base64.getEncoder().encodeToString(baos.toByteArray());
    }
}
