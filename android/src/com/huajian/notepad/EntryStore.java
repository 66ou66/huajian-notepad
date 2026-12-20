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
 * 本地存储：一个 JSON 数组，每项 { "text": "...", "time": "YYYY-MM-DD HH:mm", "lineTimes": [...] }。
 * 文件放在 App 私有目录（filesDir/entries.json），不联网、不申请任何权限。
 * 另带一个草稿文件（filesDir/draft.json）：保存失败时的兜底，防止丢内容。
 */
public final class EntryStore {

    public static final String TIME_PATTERN = "yyyy-MM-dd HH:mm";
    public static final String DATE_PATTERN = "yyyy-MM-dd";

    /** 设置项（SharedPreferences）：列表行末是否显示时间。 */
    public static final String PREFS_NAME = "huajian_settings";
    public static final String KEY_SHOW_TIME = "show_list_time";

    public static final class Entry {
        public String text;
        /** 创建时间（沿用旧字段名 time，兼容旧数据）。 */
        public String time;
        /** 更新时间；旧数据没有该字段时为 null，视图上等同于创建时间。 */
        public String updateTime;
        /** 每行右侧时间戳（与 text 按 '\n' 拆分的行一一对应），可为 null。 */
        public List<String> lineTimes;

        public Entry(String text, String time) {
            this.text = text;
            this.time = time;
        }

        public Entry(String text, String time, List<String> lineTimes) {
            this.text = text;
            this.time = time;
            this.lineTimes = lineTimes;
        }

        public String getUpdateTime() {
            return (updateTime == null || updateTime.isEmpty()) ? time : updateTime;
        }
    }

    public static final class Draft {
        public int index;
        public String text;
        public String time;
        public String updateTime;
        public List<String> lineTimes;
    }

    private final File file;
    private final File draftFile;

    public EntryStore(File file) {
        this.file = file;
        this.draftFile = new File(file.getParentFile(), "draft.json");
    }

    public static String formatTime(Date date) {
        return new SimpleDateFormat(TIME_PATTERN, Locale.getDefault()).format(date);
    }

    /** 只要日期（yyyy-MM-dd），用于空首行回车生成的标题。 */
    public static String formatDate(Date date) {
        return new SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).format(date);
    }

    /**
     * 把一段纯文本拆成「标题 + 正文」：
     * 第一个非空行作标题，其余内容作正文（正文内部换行保留）。
     */
    public static String[] splitTitleBody(String text) {
        String raw = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = raw.split("\n", -1);
        int titleLine = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].trim().isEmpty()) {
                titleLine = i;
                break;
            }
        }
        if (titleLine < 0) {
            return new String[] {"", ""};
        }
        String title = lines[titleLine].trim();
        StringBuilder body = new StringBuilder();
        for (int i = titleLine + 1; i < lines.length; i++) {
            if (body.length() > 0 || !lines[i].trim().isEmpty()) {
                if (body.length() > 0) {
                    body.append('\n');
                }
                body.append(lines[i].trim());
            }
        }
        return new String[] {title, body.toString().trim()};
    }

    /** 把「标题 + 正文」拼回单条纯文本。 */
    public static String joinTitleBody(String title, String body) {
        String t = title == null ? "" : title.trim();
        String b = body == null ? "" : body.trim();
        if (t.isEmpty()) {
            return b;
        }
        if (b.isEmpty()) {
            return t;
        }
        return t + "\n" + b;
    }

    /** 把纯文本按行拆成行列表（保留空行，末尾不额外补行）。 */
    public static List<String> linesOf(String text) {
        String raw = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        String[] parts = raw.split("\n", -1);
        List<String> lines = new ArrayList<>();
        for (String part : parts) {
            lines.add(part);
        }
        return lines;
    }

    private static List<String> readLineTimes(JSONObject obj) {
        if (!obj.has("lineTimes") || obj.isNull("lineTimes")) {
            return null;
        }
        JSONArray arr = obj.optJSONArray("lineTimes");
        if (arr == null) {
            return null;
        }
        List<String> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String value = arr.optString(i, "");
            list.add(value == null || value.equals("null") ? "" : value);
        }
        return list;
    }

    private static JSONArray toJsonArray(List<String> lineTimes) {
        JSONArray arr = new JSONArray();
        if (lineTimes != null) {
            for (String value : lineTimes) {
                arr.put(value == null ? "" : value);
            }
        }
        return arr;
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
                String updateTime = obj.has("updateTime") && !obj.isNull("updateTime")
                        ? obj.optString("updateTime", null) : null;
                if (updateTime != null && updateTime.isEmpty()) {
                    updateTime = null;
                }
                List<String> lineTimes = readLineTimes(obj);
                Entry entry = new Entry(text, time, lineTimes);
                entry.updateTime = updateTime;
                entries.add(entry);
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
                if (entry.updateTime != null) {
                    obj.put("updateTime", entry.updateTime);
                }
                if (entry.lineTimes != null && !entry.lineTimes.isEmpty()) {
                    obj.put("lineTimes", toJsonArray(entry.lineTimes));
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

    /** 保存失败时的兜底草稿：写到 filesDir/draft.json。 */
    public boolean saveDraft(int index, String text, String time, String updateTime,
            List<String> lineTimes) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("index", index);
            obj.put("text", text == null ? "" : text);
            if (time != null) {
                obj.put("time", time);
            }
            if (updateTime != null) {
                obj.put("updateTime", updateTime);
            }
            if (lineTimes != null) {
                obj.put("lineTimes", toJsonArray(lineTimes));
            }
            File parent = draftFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (OutputStreamWriter writer =
                    new OutputStreamWriter(new FileOutputStream(draftFile), StandardCharsets.UTF_8)) {
                writer.write(obj.toString());
            }
            return true;
        } catch (Exception error) {
            return false;
        }
    }

    public Draft loadDraft() {
        if (!draftFile.exists() || draftFile.length() == 0) {
            return null;
        }
        try (InputStreamReader reader =
                new InputStreamReader(new FileInputStream(draftFile), StandardCharsets.UTF_8)) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
            }
            JSONObject obj = new JSONObject(sb.toString());
            Draft draft = new Draft();
            draft.index = obj.optInt("index", -1);
            draft.text = obj.optString("text", "");
            draft.time = obj.has("time") && !obj.isNull("time") ? obj.optString("time", null) : null;
            draft.updateTime = obj.has("updateTime") && !obj.isNull("updateTime")
                    ? obj.optString("updateTime", null) : null;
            draft.lineTimes = readLineTimes(obj);
            return draft;
        } catch (Exception ignored) {
            return null;
        }
    }

    public void clearDraft() {
        try {
            if (draftFile.exists()) {
                draftFile.delete();
            }
        } catch (Exception ignored) {
            // ignore
        }
    }
}
