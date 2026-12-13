package org.geminilite;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Ultra-lightweight persistent chat session manager (saves up to 25 conversations in app-private JSON).
 * Zero SQLite/Room bloat -> < 4 KB code, instant cold load.
 */
public final class ChatHistoryStore {

    private static final String FILE_NAME = "gemini_chats.json";
    private static final int MAX_SESSIONS = 25;
    private static final int MAX_MSGS_PER_SESSION = 60;

    public static final class Session {
        public String id;
        public String title;
        public long updatedAt;
        public final List<GeminiApiClient.ChatMsg> messages = new ArrayList<GeminiApiClient.ChatMsg>();

        public Session(String id, String title, long updatedAt) {
            this.id = id;
            this.title = title;
            this.updatedAt = updatedAt;
        }
    }

    private ChatHistoryStore() {}

    public static List<Session> loadAll(Context ctx) {
        List<Session> list = new ArrayList<Session>();
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (!f.exists()) return list;
        try {
            FileInputStream fis = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            fis.close();

            JSONArray arr = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Session s = new Session(
                        o.optString("id", String.valueOf(System.currentTimeMillis() + i)),
                        o.optString("title", "Чат"),
                        o.optLong("updatedAt", System.currentTimeMillis())
                );
                JSONArray msgs = o.optJSONArray("messages");
                if (msgs != null) {
                    for (int j = 0; j < msgs.length(); j++) {
                        JSONObject m = msgs.getJSONObject(j);
                        s.messages.add(new GeminiApiClient.ChatMsg(
                                m.optBoolean("u", false),
                                m.optString("t", ""),
                                null,
                                null
                        ));
                    }
                }
                list.add(s);
            }
        } catch (Throwable ignored) {}
        return list;
    }

    public static void saveAll(Context ctx, List<Session> sessions) {
        try {
            JSONArray arr = new JSONArray();
            int count = Math.min(sessions.size(), MAX_SESSIONS);
            for (int i = 0; i < count; i++) {
                Session s = sessions.get(i);
                if (s.messages.isEmpty()) continue;
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("title", s.title != null ? s.title : "Чат");
                o.put("updatedAt", s.updatedAt);

                JSONArray msgs = new JSONArray();
                int start = Math.max(0, s.messages.size() - MAX_MSGS_PER_SESSION);
                for (int j = start; j < s.messages.size(); j++) {
                    GeminiApiClient.ChatMsg m = s.messages.get(j);
                    if (m.isTypingIndicator) continue;
                    JSONObject mo = new JSONObject();
                    mo.put("u", m.isUser);
                    mo.put("t", m.text != null ? m.text : "");
                    msgs.put(mo);
                }
                o.put("messages", msgs);
                arr.put(o);
            }
            File f = new File(ctx.getFilesDir(), FILE_NAME);
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
        } catch (Throwable ignored) {}
    }

    public static String deriveTitle(String firstPrompt) {
        if (firstPrompt == null) return "Новый чат";
        String clean = firstPrompt.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) return "Фото-вопрос";
        return clean.length() > 34 ? (clean.substring(0, 34) + "…") : clean;
    }
}
