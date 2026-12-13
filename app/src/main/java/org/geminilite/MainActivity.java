package org.geminilite;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Ultra-lightweight Gemini AI Chat + Photo Upload + Persistent History client for Android 7.0+ (API 24+).
 * Zero external libraries -> APK < 40 KB, RAM ~12-18 MB.
 */
public final class MainActivity extends Activity {

    private static final int REQ_PICK_PHOTO = 2001;
    private static final String PREFS = "gemini_lite_prefs";
    private static final String KEY_API_KEY = "api_key";
    private static final String KEY_MODEL = "model";
    private static final String KEY_SYS_PROMPT = "sys_prompt";

    private static final String[] MODELS = new String[]{
            "gemini-4-hydrogen",
            "gemini-4-neon",
            "gemini-4-carbon",
            "gemini-4-argon",
            "gemini-3.8-flash",
            "gemini-3.1-pro-preview",
            "gemini-flash-latest",
            "gemini-pro-latest"
    };

    private static final String[] TYPING_FRAMES = new String[]{
            "● Gemini думает   ",
            "● Gemini думает . ",
            "● Gemini думает ..",
            "● Gemini думает ..."
    };

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private List<ChatHistoryStore.Session> sessions = new ArrayList<ChatHistoryStore.Session>();
    private ChatHistoryStore.Session currentSession;

    private ListView listView;
    private MsgAdapter adapter;
    private EditText etPrompt;
    private Button btnSend;
    private TextView tvModelBadge;
    private LinearLayout attachBar;
    private ImageView ivAttachPreview;
    private TextView tvAttachInfo;

    private GeminiApiClient.EncodedPhoto pendingPhoto = null;
    private GeminiApiClient.ChatMsg typingBubble = null;
    private int typingFrame = 0;
    private boolean isSending = false;

    private final Runnable typingTicker = new Runnable() {
        @Override
        public void run() {
            if (!isSending || typingBubble == null) return;
            typingFrame = (typingFrame + 1) % TYPING_FRAMES.length;
            typingBubble.text = TYPING_FRAMES[typingFrame];
            adapter.notifyDataSetChanged();
            mainHandler.postDelayed(this, 320);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        sessions = ChatHistoryStore.loadAll(this);
        if (sessions.isEmpty()) {
            startNewSession(false);
            if (getApiKey().isEmpty()) {
                currentSession.messages.add(new GeminiApiClient.ChatMsg(
                        false,
                        "Привет! Нажми «Настройки» вверху и вставь свой Gemini API-ключ. После этого можно общаться, переключать модели (Hydrogen / Neon / Pro) и прикреплять фото через «+».",
                        null, null
                ));
            }
        } else {
            currentSession = sessions.get(0);
        }
        adapter.notifyDataSetChanged();
        if (!currentSession.messages.isEmpty()) {
            listView.setSelection(currentSession.messages.size() - 1);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        ChatHistoryStore.saveAll(this, sessions);
    }

    private void startNewSession(boolean savePrevious) {
        if (savePrevious) {
            ChatHistoryStore.saveAll(this, sessions);
        }
        ChatHistoryStore.Session s = new ChatHistoryStore.Session(
                String.valueOf(System.currentTimeMillis()),
                "Новый чат",
                System.currentTimeMillis()
        );
        sessions.add(0, s);
        currentSession = s;
        clearPendingPhoto();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rect(int color, float radDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(radDp));
        return d;
    }

    private SharedPreferences sp() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private String getApiKey() {
        return sp().getString(KEY_API_KEY, "");
    }

    private String getModel() {
        return sp().getString(KEY_MODEL, MODELS[0]);
    }

    private String getSysPrompt() {
        return sp().getString(KEY_SYS_PROMPT,
                "Отвечай кратко и по делу на языке пользователя. Формулы пиши читаемым текстом с Unicode (дроби через /, степени через ² ³ или ^, корни через √) без громоздкого LaTeX.");
    }

    private void buildUi() {
        int p12 = dp(12);
        int p8 = dp(8);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F131D);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(0xFF131722);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(p12, 0, p12, 0);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Gemini Lite");
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(0xFFFFFFFF);
        titleCol.addView(tvTitle);

        tvModelBadge = new TextView(this);
        tvModelBadge.setText(getModel());
        tvModelBadge.setTextSize(11);
        tvModelBadge.setTextColor(0xFF8AB4F8);
        titleCol.addView(tvModelBadge);

        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnHistory = new TextView(this);
        btnHistory.setText("Чаты");
        btnHistory.setTextSize(13);
        btnHistory.setTextColor(0xFFD2E3FC);
        btnHistory.setPadding(p8, p8, p8, p8);
        btnHistory.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHistoryDialog(); }
        });
        header.addView(btnHistory);

        TextView btnNew = new TextView(this);
        btnNew.setText("+ Новый");
        btnNew.setTextSize(13);
        btnNew.setTextColor(0xFF9AA0B2);
        btnNew.setPadding(p8, p8, p8, p8);
        btnNew.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isSending) {
                    startNewSession(true);
                    Toast.makeText(MainActivity.this, "Новый диалог", Toast.LENGTH_SHORT).show();
                }
            }
        });
        header.addView(btnNew);

        TextView btnSettings = new TextView(this);
        btnSettings.setText("Настройки");
        btnSettings.setTextSize(13);
        btnSettings.setTextColor(0xFF8AB4F8);
        btnSettings.setPadding(p8, p8, 0, p8);
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettingsDialog(); }
        });
        header.addView(btnSettings);

        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // Chat list
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        listView.setStackFromBottom(true);
        listView.setScrollingCacheEnabled(false);
        adapter = new MsgAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                if (currentSession != null && position >= 0 && position < currentSession.messages.size()) {
                    GeminiApiClient.ChatMsg m = currentSession.messages.get(position);
                    if (m.isTypingIndicator) return true;
                    String txt = m.text;
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null && txt != null && !txt.isEmpty()) {
                        cm.setPrimaryClip(ClipData.newPlainText("gemini", txt));
                        Toast.makeText(MainActivity.this, "Скопировано", Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
                return false;
            }
        });
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Attached photo preview bar
        attachBar = new LinearLayout(this);
        attachBar.setOrientation(LinearLayout.HORIZONTAL);
        attachBar.setBackgroundColor(0xFF1A2030);
        attachBar.setGravity(Gravity.CENTER_VERTICAL);
        attachBar.setPadding(p12, dp(6), p12, dp(6));
        attachBar.setVisibility(View.GONE);

        ivAttachPreview = new ImageView(this);
        ivAttachPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        attachBar.addView(ivAttachPreview, new LinearLayout.LayoutParams(dp(44), dp(44)));

        tvAttachInfo = new TextView(this);
        tvAttachInfo.setTextColor(0xFFD2E3FC);
        tvAttachInfo.setTextSize(12);
        tvAttachInfo.setPadding(p8, 0, p8, 0);
        attachBar.addView(tvAttachInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnRemovePhoto = new TextView(this);
        btnRemovePhoto.setText("✕");
        btnRemovePhoto.setTextSize(18);
        btnRemovePhoto.setTextColor(0xFFEF5350);
        btnRemovePhoto.setPadding(p8, dp(4), p8, dp(4));
        btnRemovePhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { clearPendingPhoto(); }
        });
        attachBar.addView(btnRemovePhoto);
        root.addView(attachBar);

        // Input bar
        LinearLayout inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setBackgroundColor(0xFF131722);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        inputBar.setPadding(p8, p8, p8, p8);

        Button btnPhoto = new Button(this);
        btnPhoto.setText("+");
        btnPhoto.setTextSize(20);
        btnPhoto.setTextColor(0xFFFFFFFF);
        btnPhoto.setBackground(rect(0xFF252D40, 8));
        btnPhoto.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickPhoto(); }
        });
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        phLp.rightMargin = p8;
        inputBar.addView(btnPhoto, phLp);

        etPrompt = new EditText(this);
        etPrompt.setHint("Спросите Gemini...");
        etPrompt.setTextColor(0xFFFFFFFF);
        etPrompt.setHintTextColor(0xFF6B7487);
        etPrompt.setBackground(rect(0xFF1D2434, 8));
        etPrompt.setPadding(p12, p8, p12, p8);
        etPrompt.setMaxLines(4);
        etPrompt.setTextSize(14);
        inputBar.addView(etPrompt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnSend = new Button(this);
        btnSend.setText("→");
        btnSend.setTextSize(18);
        btnSend.setTextColor(0xFFFFFFFF);
        btnSend.setBackground(rect(0xFF1A73E8, 8));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(46), dp(42));
        sLp.leftMargin = p8;
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendMessage(); }
        });
        inputBar.addView(btnSend, sLp);

        root.addView(inputBar);
        setContentView(root);
    }

    private void pickPhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_PHOTO);
        } catch (Throwable t) {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_PHOTO);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            Toast.makeText(this, "Сжатие фото...", Toast.LENGTH_SHORT).show();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        final GeminiApiClient.EncodedPhoto photo =
                                GeminiApiClient.loadAndCompressPhoto(getContentResolver(), uri);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                pendingPhoto = photo;
                                ivAttachPreview.setImageBitmap(photo.thumb);
                                tvAttachInfo.setText("Фото прикреплено (~" + photo.sizeKb + " КБ)");
                                attachBar.setVisibility(View.VISIBLE);
                            }
                        });
                    } catch (final Throwable t) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "Ошибка фото: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
            }, "gemini-photo").start();
        }
    }

    private void clearPendingPhoto() {
        pendingPhoto = null;
        if (ivAttachPreview != null) ivAttachPreview.setImageDrawable(null);
        if (attachBar != null) attachBar.setVisibility(View.GONE);
    }

    private void sendMessage() {
        if (isSending || currentSession == null) return;
        String prompt = etPrompt.getText().toString().trim();
        if (prompt.isEmpty() && pendingPhoto == null) return;
        if (prompt.isEmpty()) prompt = "Что изображено на этом фото?";

        final String apiKey = getApiKey();
        if (apiKey.isEmpty()) {
            showSettingsDialog();
            Toast.makeText(this, "Сначала вставьте Gemini API-ключ", Toast.LENGTH_SHORT).show();
            return;
        }

        GeminiApiClient.EncodedPhoto photo = pendingPhoto;
        etPrompt.setText("");
        clearPendingPhoto();

        if ("Новый чат".equals(currentSession.title) || currentSession.messages.isEmpty()) {
            currentSession.title = ChatHistoryStore.deriveTitle(prompt);
        }
        currentSession.updatedAt = System.currentTimeMillis();

        currentSession.messages.add(new GeminiApiClient.ChatMsg(
                true,
                prompt,
                photo != null ? photo.thumb : null,
                photo != null ? photo.base64Jpeg : null
        ));

        final List<GeminiApiClient.ChatMsg> snapshot = new ArrayList<GeminiApiClient.ChatMsg>(currentSession.messages);

        // Add animated typing bubble while waiting for AI response
        typingFrame = 0;
        typingBubble = new GeminiApiClient.ChatMsg(false, TYPING_FRAMES[0], null, null, true);
        currentSession.messages.add(typingBubble);

        adapter.notifyDataSetChanged();
        listView.setSelection(currentSession.messages.size() - 1);

        isSending = true;
        btnSend.setEnabled(false);
        btnSend.setText("...");
        mainHandler.postDelayed(typingTicker, 320);

        final String model = getModel();
        final String sys = getSysPrompt();

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final String reply = GeminiApiClient.sendChat(apiKey, model, sys, snapshot);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            finishSending(reply);
                        }
                    });
                } catch (final Throwable t) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            finishSending("Ошибка: " + t.getMessage());
                        }
                    });
                }
            }
        }, "gemini-req").start();
    }

    private void finishSending(String replyText) {
        isSending = false;
        mainHandler.removeCallbacks(typingTicker);
        if (currentSession != null && typingBubble != null) {
            currentSession.messages.remove(typingBubble);
            currentSession.messages.add(new GeminiApiClient.ChatMsg(false, replyText, null, null));
            currentSession.updatedAt = System.currentTimeMillis();
            ChatHistoryStore.saveAll(this, sessions);
        }
        typingBubble = null;
        btnSend.setEnabled(true);
        btnSend.setText("→");
        adapter.notifyDataSetChanged();
        if (currentSession != null && !currentSession.messages.isEmpty()) {
            listView.setSelection(currentSession.messages.size() - 1);
        }
    }

    private void showHistoryDialog() {
        final List<ChatHistoryStore.Session> nonEmpty = new ArrayList<ChatHistoryStore.Session>();
        for (ChatHistoryStore.Session s : sessions) {
            if (!s.messages.isEmpty() || s == currentSession) {
                nonEmpty.add(s);
            }
        }
        if (nonEmpty.isEmpty()) {
            Toast.makeText(this, "История чатов пуста", Toast.LENGTH_SHORT).show();
            return;
        }
        final CharSequence[] titles = new CharSequence[nonEmpty.size()];
        for (int i = 0; i < nonEmpty.size(); i++) {
            ChatHistoryStore.Session s = nonEmpty.get(i);
            String prefix = (s == currentSession) ? "▶ " : "";
            titles[i] = prefix + s.title + " (" + s.messages.size() + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("История чатов")
                .setItems(titles, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (isSending) return;
                        currentSession = nonEmpty.get(which);
                        clearPendingPhoto();
                        adapter.notifyDataSetChanged();
                        if (!currentSession.messages.isEmpty()) {
                            listView.setSelection(currentSession.messages.size() - 1);
                        }
                    }
                })
                .setNeutralButton("Очистить всё", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (isSending) return;
                        sessions.clear();
                        startNewSession(true);
                        Toast.makeText(MainActivity.this, "История очищена", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void showSettingsDialog() {
        int p12 = dp(12);
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p12, p12, p12, p12);
        scroll.addView(box);

        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        TextView tvMem = new TextView(this);
        tvMem.setText("ОЗУ сейчас: " + (mi.getTotalPss() / 1024L) + " МБ PSS\nКлюч: aistudio.google.com/apikey");
        tvMem.setTextSize(12);
        box.addView(tvMem);

        final EditText etKey = new EditText(this);
        etKey.setHint("Gemini API Key (AIzaSy... / AQ...)");
        etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etKey.setText(getApiKey());
        box.addView(etKey);

        final EditText etSys = new EditText(this);
        etSys.setHint("Системная инструкция");
        etSys.setText(getSysPrompt());
        box.addView(etSys);

        final EditText etCustomModel = new EditText(this);
        etCustomModel.setHint("Своя модель (опционально, например gemini-4-hydrogen)");
        String curModel = getModel();
        boolean isPreset = false;
        for (String m : MODELS) {
            if (m.equals(curModel)) { isPreset = true; break; }
        }
        if (!isPreset) etCustomModel.setText(curModel);
        box.addView(etCustomModel);

        final RadioGroup rg = new RadioGroup(this);
        for (int i = 0; i < MODELS.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(300 + i);
            rb.setText(MODELS[i]);
            rb.setChecked(MODELS[i].equals(curModel));
            rg.addView(rb);
        }
        box.addView(rg);

        new AlertDialog.Builder(this)
                .setTitle("Настройки Gemini Lite")
                .setView(scroll)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String custom = etCustomModel.getText().toString().trim();
                        int idx = rg.getCheckedRadioButtonId() - 300;
                        String preset = (idx >= 0 && idx < MODELS.length) ? MODELS[idx] : MODELS[0];
                        String chosen = !custom.isEmpty() ? custom : preset;
                        sp().edit()
                                .putString(KEY_API_KEY, etKey.getText().toString().trim())
                                .putString(KEY_SYS_PROMPT, etSys.getText().toString().trim())
                                .putString(KEY_MODEL, chosen)
                                .apply();
                        tvModelBadge.setText(chosen);
                        Toast.makeText(MainActivity.this, "Сохранено (" + chosen + ")", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private final class MsgAdapter extends BaseAdapter {
        @Override public int getCount() {
            return currentSession != null ? currentSession.messages.size() : 0;
        }
        @Override public GeminiApiClient.ChatMsg getItem(int p) {
            return currentSession.messages.get(p);
        }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                int p10 = dp(10);
                int p6 = dp(6);
                LinearLayout wrap = new LinearLayout(MainActivity.this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setPadding(p10, dp(4), p10, dp(4));

                LinearLayout bubble = new LinearLayout(MainActivity.this);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(p10, p6, p10, p6);

                ImageView iv = new ImageView(MainActivity.this);
                iv.setAdjustViewBounds(true);
                iv.setMaxWidth(dp(180));
                iv.setMaxHeight(dp(180));
                bubble.addView(iv);

                TextView tv = new TextView(MainActivity.this);
                tv.setTextSize(14);
                tv.setTextColor(0xFFF1F3F8);
                bubble.addView(tv);

                wrap.addView(bubble, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                h = new Holder(wrap, bubble, iv, tv);
                wrap.setTag(h);
                convertView = wrap;
            } else {
                h = (Holder) convertView.getTag();
            }

            GeminiApiClient.ChatMsg m = currentSession.messages.get(position);
            h.wrap.setGravity(m.isUser ? Gravity.END : Gravity.START);
            if (m.isTypingIndicator) {
                h.bubble.setBackground(rect(0xFF222B42, 10));
                h.tv.setTextColor(0xFF8AB4F8);
                h.tv.setTypeface(Typeface.MONOSPACE);
            } else {
                h.bubble.setBackground(rect(m.isUser ? 0xFF1A4B8C : 0xFF1B2233, 10));
                h.tv.setTextColor(0xFFF1F3F8);
                h.tv.setTypeface(Typeface.DEFAULT);
            }
            if (m.previewThumb != null) {
                h.iv.setVisibility(View.VISIBLE);
                h.iv.setImageBitmap(m.previewThumb);
            } else {
                h.iv.setVisibility(View.GONE);
                h.iv.setImageDrawable(null);
            }
            h.tv.setText(m.text != null ? (m.isUser || m.isTypingIndicator ? m.text : MathTextFormatter.format(m.text)) : "");
            return convertView;
        }
    }

    private static final class Holder {
        final LinearLayout wrap, bubble;
        final ImageView iv;
        final TextView tv;
        Holder(LinearLayout w, LinearLayout b, ImageView i, TextView t) {
            this.wrap = w; this.bubble = b; this.iv = i; this.tv = t;
        }
    }
}
