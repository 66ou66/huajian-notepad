package com.huajian.notepad;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 本地存储：一个 JSON 数组，每项 { "text": "...", "time": "YYYY-MM-DD HH:mm" }。
 * 文件放在 App 私有目录（filesDir/entries.json），不联网、不申请任何权限。
 */
public final class EntryStore {

    public static final String TIME_PATTERN = "yyyy-MM-dd HH:mm";

    public static final class Entry {
        public String text;
        public String time;

        public Entry(String text, String time) {
            this.text = text;
            this.time = time;
        }
    }

    private final File file;

    public EntryStore(File file) {
        this.file = file;
    }

    public static String formatTime(Date date) {
        return new SimpleDateFormat(TIME_PATTERN, Locale.getDefault()).format(date);
    }

    public List<Entry> load() {
        List<Entry> entries = new ArrayList<>();
        if (!file.exists() || file.length() == 0) {
            return entries;
        }
        try (InputStreamReader reader =
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
            }
            JSONArray array = new JSONArray(sb.toString());
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String text = obj.optString("text", "");
                String time = obj.has("time") && !obj.isNull("time") ? obj.optString("time", "") : null;
                if (time != null && time.isEmpty()) {
                    time = null;
                }
                entries.add(new Entry(text, time));
            }
        } catch (Exception ignored) {
            // 文件损坏或格式异常：返回已读到的内容（避免启动崩溃）
        }
        return entries;
    }

    public boolean save(List<Entry> entries) {
        try {
            JSONArray array = new JSONArray();
            for (Entry entry : entries) {
                JSONObject obj = new JSONObject();
                obj.put("text", entry.text);
                if (entry.time != null) {
                    obj.put("time", entry.time);
                }
                array.put(obj);
            }
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (OutputStreamWriter writer =
                    new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                writer.write(array.toString());
            }
            return true;
        } catch (Exception error) {
            return false;
        }
    }
}