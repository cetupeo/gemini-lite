package org.geminilite;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Zero-dependency HTTPS client for Google Gemini REST API (v1beta).
 * - Sends API key via HTTP header `x-goog-api-key` (never leaked in URLs/logs).
 * - Downsamples attached images to <= 1024px RGB_565 JPEG (~60-150 KB) so Android 7 never OOMs.
 */
public final class GeminiApiClient {

    public static final class ChatMsg {
        public final boolean isUser;
        public String text;
        public final Bitmap previewThumb;
        public final String imageBase64;
        public final boolean isTypingIndicator;

        public ChatMsg(boolean isUser, String text, Bitmap previewThumb, String imageBase64) {
            this(isUser, text, previewThumb, imageBase64, false);
        }

        public ChatMsg(boolean isUser, String text, Bitmap previewThumb, String imageBase64, boolean isTypingIndicator) {
            this.isUser = isUser;
            this.text = text;
            this.previewThumb = previewThumb;
            this.imageBase64 = imageBase64;
            this.isTypingIndicator = isTypingIndicator;
        }
    }

    public static final class EncodedPhoto {
        public final String base64Jpeg;
        public final Bitmap thumb;
        public final int sizeKb;

        public EncodedPhoto(String b64, Bitmap thumb, int sizeKb) {
            this.base64Jpeg = b64;
            this.thumb = thumb;
            this.sizeKb = sizeKb;
        }
    }

    private GeminiApiClient() {}

    public static EncodedPhoto loadAndCompressPhoto(ContentResolver cr, Uri uri) throws Exception {
        // 1. Read bounds only
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream is1 = cr.openInputStream(uri);
        if (is1 == null) throw new Exception("Не удалось открыть фото");
        BitmapFactory.decodeStream(is1, null, bounds);
        is1.close();

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new Exception("Неподдерживаемый формат изображения");
        }

        // 2. Downsample to <= 1024px using RGB_565 (half the RAM of ARGB_8888)
        int sample = 1;
        while ((bounds.outWidth / sample) > 1024 || (bounds.outHeight / sample) > 1024) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.RGB_565;

        InputStream is2 = cr.openInputStream(uri);
        if (is2 == null) throw new Exception("Не удалось прочитать фото");
        Bitmap bmp = BitmapFactory.decodeStream(is2, null, opts);
        is2.close();
        if (bmp == null) throw new Exception("Ошибка декодирования фото");

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 78, bos);
        byte[] jpeg = bos.toByteArray();

        // Create tiny preview thumbnail (<= 160px) and recycle full bitmap immediately
        int tw = Math.min(160, bmp.getWidth());
        int th = Math.max(1, (int) (bmp.getHeight() * ((float) tw / bmp.getWidth())));
        Bitmap thumb = Bitmap.createScaledBitmap(bmp, tw, th, true);
        if (thumb != bmp) bmp.recycle();

        String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
        return new EncodedPhoto(b64, thumb, Math.max(1, jpeg.length / 1024));
    }

    public static String sendChat(
            String apiKey,
            String model,
            String systemPrompt,
            List<ChatMsg> history
    ) throws Exception {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new Exception("Укажите Gemini API ключ в Настройках (aistudio.google.com/apikey)");
        }
        String safeModel = (model == null || model.trim().isEmpty()) ? "gemini-flash-latest" : model.trim();
        // Whitelist model identifier characters to prevent URL path injection
        if (!safeModel.matches("[a-zA-Z0-9._-]+")) {
            throw new Exception("Некорректное имя модели");
        }

        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/"
                + safeModel + ":generateContent";

        JSONObject body = new JSONObject();

        if (systemPrompt != null && !systemPrompt.trim().isEmpty()) {
            JSONObject sys = new JSONObject();
            JSONArray sp = new JSONArray();
            JSONObject st = new JSONObject();
            st.put("text", systemPrompt.trim());
            sp.put(st);
            sys.put("parts", sp);
            body.put("system_instruction", sys);
        }

        // Send up to last 14 turns for low RAM & fast responses
        JSONArray contents = new JSONArray();
        int start = Math.max(0, history.size() - 14);
        for (int i = start; i < history.size(); i++) {
            ChatMsg m = history.get(i);
            JSONObject turn = new JSONObject();
            turn.put("role", m.isUser ? "user" : "model");
            JSONArray parts = new JSONArray();

            if (m.text != null && !m.text.isEmpty()) {
                JSONObject pText = new JSONObject();
                pText.put("text", m.text);
                parts.put(pText);
            }
            // Attach inline image only for the latest message to keep payload small
            if (i == history.size() - 1 && m.imageBase64 != null && !m.imageBase64.isEmpty()) {
                JSONObject inline = new JSONObject();
                inline.put("mime_type", "image/jpeg");
                inline.put("data", m.imageBase64);
                JSONObject pImg = new JSONObject();
                pImg.put("inline_data", inline);
                parts.put(pImg);
            }
            if (parts.length() > 0) {
                turn.put("parts", parts);
                contents.put(turn);
            }
        }
        body.put("contents", contents);

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("x-goog-api-key", apiKey.trim());

        byte[] outBytes = body.toString().getBytes(StandardCharsets.UTF_8);
        OutputStream os = conn.getOutputStream();
        os.write(outBytes);
        os.flush();
        os.close();

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        ByteArrayOutputStream resp = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > 2 * 1024 * 1024) break;
                resp.write(buf, 0, n);
            }
            is.close();
        }
        conn.disconnect();

        String respStr = new String(resp.toByteArray(), StandardCharsets.UTF_8);
        if (code < 200 || code >= 300) {
            String errMsg = "HTTP " + code;
            try {
                JSONObject errObj = new JSONObject(respStr).optJSONObject("error");
                if (errObj != null) errMsg = errObj.optString("message", errMsg);
            } catch (Throwable ignored) {}
            throw new Exception(errMsg);
        }

        JSONObject root = new JSONObject(respStr);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            throw new Exception("Пустой ответ от Gemini");
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        JSONArray parts = content != null ? content.optJSONArray("parts") : null;
        if (parts == null || parts.length() == 0) {
            throw new Exception("Нет текста в ответе");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            String t = parts.getJSONObject(i).optString("text", "");
            if (!t.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
        }
        return sb.length() > 0 ? sb.toString() : "(Пустой ответ)";
    }
}
