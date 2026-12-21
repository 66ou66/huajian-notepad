package com.huajian.notepad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 纯文本多行编辑页（照示例：顶栏 返回 / 撤销 / 重做 / ✓，其余收进菜单）：
 * - 写完一行按回车，该行右侧自动显示灰色时间戳（不进入正文）；
 * - 输入时实时自动保存；点 ✓ 保存但不退出；点返回自动保存并回到列表；
 * - 保存失败时写入草稿，下次打开自动恢复。
 */
public class EditActivity extends Activity
        implements TextWatcher, Runnable, ViewTreeObserver.OnGlobalLayoutListener {

    public static final String EXTRA_ENTRY_INDEX = "entry_index";

    private static final int COLOR_BG = 0xFF000000;
    private static final int COLOR_DIVIDER = 0xFF1F1F1F;
    private static final int COLOR_TEXT = 0xFFF2F2F2;
    private static final int COLOR_TIME = 0xFF9A9A9A;
    private static final int COLOR_GHOST = 0xFF6E6E6E;
    private static final int COLOR_RIPPLE = 0x33FFFFFF;
    private static final long SAVE_DEBOUNCE_MS = 600;
    private static final long UNDO_COALESCE_MS = 700;

    private static final class Snapshot {
        final String text;
        final ArrayList<String> lineTimes;
        final int selection;

        Snapshot(String text, List<String> lineTimes, int selection) {
            this.text = text;
            this.lineTimes = lineTimes == null ? new ArrayList<>() : new ArrayList<>(lineTimes);
            this.selection = selection;
        }
    }

    private EntryStore store;
    private final List<EntryStore.Entry> entries = new ArrayList<>();
    private int entryIndex = -1;
    private String originalText = "";
    private boolean finishedSaving;

    private LineTimeEditText editor;
    private TextView headerTitle;
    private ImageView undoIcon;
    private ImageView redoIcon;
    private ImageView eyeIcon;
    private FrameLayout backBtn;
    private FrameLayout undoBtn;
    private FrameLayout redoBtn;
    private FrameLayout checkBtn;
    private FrameLayout eyeBtn;
    private FrameLayout deleteBtn;
    private LinearLayout rootView;
    private boolean editingState = false;
    private boolean appliedEditingState = false;
    private int lastSelection = 0;
    private boolean showLineTimes = true;
    private boolean enterJustPressed;
    private boolean enterOnEmptyFirstLine;

    private final ArrayList<String> lineTimes = new ArrayList<>();
    private final ArrayList<Snapshot> undoStack = new ArrayList<>();
    private final ArrayList<Snapshot> redoStack = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean restoring;
    private char removedChar;
    private Snapshot pendingBefore;
    private long lastUndoPushAt;
    private boolean dirty;

    @Override
    public void run() {
        persistRealtime();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(COLOR_BG);
        window.setNavigationBarColor(COLOR_BG);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        store = new EntryStore(new File(getFilesDir(), "entries.json"));
        entries.addAll(store.load());

        entryIndex = getIntent().getIntExtra(EXTRA_ENTRY_INDEX, -1);
        boolean isNew = entryIndex < 0 || entryIndex >= entries.size();

        String text = "";
        String time = null;
        List<String> savedLineTimes = null;
        if (!isNew) {
            EntryStore.Entry entry = entries.get(entryIndex);
            text = entry.text == null ? "" : entry.text;
            time = entry.time;
            savedLineTimes = entry.lineTimes;
        } else {
            entryIndex = -1;
        }
        originalText = text;

        // 草稿恢复（上次保存失败或 App 被杀）
        EntryStore.Draft draft = store.loadDraft();
        boolean restoredDraft = false;
        if (draft != null && draft.text != null && !draft.text.trim().isEmpty()) {
            boolean matchExisting = entryIndex >= 0 && draft.index == entryIndex;
            boolean matchNew = entryIndex < 0
                    && (draft.index < 0 || draft.index >= entries.size());
            if (matchExisting || matchNew) {
                text = draft.text;
                savedLineTimes = draft.lineTimes;
                if (draft.index >= 0 && time == null) {
                    time = draft.time;
                }
                restoredDraft = true;
            }
        }

        if (savedLineTimes != null) {
            lineTimes.addAll(savedLineTimes);
        }
        int lineCount = EntryStore.linesOf(text).size();
        while (lineTimes.size() < lineCount) {
            lineTimes.add("");
        }
        while (lineTimes.size() > lineCount) {
            lineTimes.remove(lineTimes.size() - 1);
        }

        showLineTimes = getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(EntryStore.KEY_SHOW_TIME, true);
        setContentView(buildRoot(isNew));
        restoring = true;
        editor.setText(text);
        editor.setLineTimes(lineTimes);
        editor.setShowTimes(showLineTimes);
        editor.setSelection(editor.getText().length());
        restoring = false;
        updateUndoButtons();
        if (restoredDraft) {
            Toast.makeText(this, "已恢复上次未保存的草稿", Toast.LENGTH_SHORT).show();
        }
        if (isNew && !restoredDraft) {
            editor.requestFocus();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private RippleDrawable rippleCircle() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(COLOR_RIPPLE), null, mask);
    }

    private ImageView iconView(int iconRes, int tint) {
        ImageView view = new ImageView(this);
        view.setImageResource(iconRes);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return view;
    }

    private FrameLayout iconButton(int iconRes, String description, int tint,
            View.OnClickListener click) {
        FrameLayout button = new FrameLayout(this);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(rippleCircle());
        button.setContentDescription(description);
        ImageView icon = iconView(iconRes, tint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(24), dp(24));
        lp.gravity = Gravity.CENTER;
        button.addView(icon, lp);
        if (click != null) {
            button.setOnClickListener(click);
        }
        return button;
    }

    private int headerColor(boolean enabled) {
        return enabled ? COLOR_TEXT : COLOR_GHOST;
    }

    private View buildRoot(boolean isNew) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        // 顶栏：返回 | 标题 | 撤销 重做 ✓ ⋮
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(10), dp(8), dp(8));

        backBtn = iconButton(R.drawable.ic_arrow_back, "返回并保存", COLOR_TEXT,
                v -> finishWithSave());
        bar.addView(backBtn, new LinearLayout.LayoutParams(dp(46), dp(46)));

        headerTitle = new TextView(this);
        headerTitle.setText(isNew ? "新建笔记" : "编辑笔记");
        headerTitle.setTextColor(COLOR_TEXT);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        headerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams headerLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headerLp.leftMargin = dp(6);
        bar.addView(headerTitle, headerLp);

        undoBtn = iconButton(R.drawable.ic_undo, "撤销", COLOR_TEXT, v -> undo());
        undoIcon = (ImageView) undoBtn.getChildAt(0);
        bar.addView(undoBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        redoBtn = iconButton(R.drawable.ic_redo, "重做", COLOR_TEXT, v -> redo());
        redoIcon = (ImageView) redoBtn.getChildAt(0);
        bar.addView(redoBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        checkBtn = iconButton(R.drawable.ic_check, "保存", COLOR_TEXT, v -> onSaveClicked());
        bar.addView(checkBtn, new LinearLayout.LayoutParams(dp(42), dp(46)));

        // 列表时间显示开关（眼睛：亮=显示，灰=隐藏）
        boolean showTime = getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(EntryStore.KEY_SHOW_TIME, true);
        eyeBtn = iconButton(R.drawable.ic_eye, "切换列表时间显示",
                showTime ? COLOR_TEXT : COLOR_GHOST, v -> toggleListTime());
        eyeIcon = (ImageView) eyeBtn.getChildAt(0);
        bar.addView(eyeBtn, new LinearLayout.LayoutParams(dp(38), dp(46)));

        if (!isNew) {
            deleteBtn = iconButton(R.drawable.ic_delete, "删除笔记", COLOR_TIME,
                    v -> confirmDelete());
            bar.addView(deleteBtn, new LinearLayout.LayoutParams(dp(38), dp(46)));
        }

        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_DIVIDER);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // 纯文本多行编辑器（每行右侧可叠加时间戳）
        editor = new LineTimeEditText(this);
        editor.setHint("写点什么……");
        editor.setHintTextColor(COLOR_GHOST);
        editor.setTextColor(COLOR_TEXT);
        editor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        editor.setBackground(null);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setHighlightColor(0x40FFFFFF);
        editor.setLineSpacing(dp(6), 1f);
        // 右侧留出时间戳的位置，正文自动换行不会压在时间上
        editor.setPadding(dp(20), dp(14), dp(112), dp(24));
        editor.addTextChangedListener(this);
        editor.setOnTouchListener((v, event) -> {
            if (!editingState) {
                setEditingState(true);
            }
            return false;
        });
        editor.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && lastSelection > 0) {
                int pos = Math.min(lastSelection, editor.getText().length());
                editor.setSelection(pos);
            }
        });
        root.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        rootView = root;
        root.getViewTreeObserver().addOnGlobalLayoutListener(this);
        setEditingState(false);

        return root;
    }

    private boolean lastImeVisible;

    @Override
    public void onGlobalLayout() {
        if (rootView == null) {
            return;
        }
        Rect r = new Rect();
        rootView.getWindowVisibleDisplayFrame(r);
        int heightDiff = rootView.getRootView().getHeight() - r.bottom;
        boolean visible = heightDiff > dp(120);
        if (visible != lastImeVisible) {
            lastImeVisible = visible;
            if (!visible) {
                // 键盘被收起（系统返回键 / 点保存）：先保存再回到非编辑态
                saveOnLeaveEditing();
            }
            setEditingState(visible);
        }
    }

    private void hideKeyboard() {
        if (editor == null) {
            return;
        }
        InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
        }
    }

    private void saveOnLeaveEditing() {
        if (editor == null || finishedSaving) {
            return;
        }
        if (!editor.getText().toString().trim().isEmpty()) {
            handler.removeCallbacks(this);
            persistRealtime();
        }
    }

    private void setEditingState(boolean editing) {
        if (editingState == editing && appliedEditingState) {
            return;
        }
        editingState = editing;
        appliedEditingState = true;
        int editVis = editing ? View.VISIBLE : View.GONE;
        int viewVis = editing ? View.GONE : View.VISIBLE;
        if (backBtn != null) {
            backBtn.setVisibility(View.VISIBLE);
        }
        if (undoBtn != null) {
            undoBtn.setVisibility(editVis);
        }
        if (redoBtn != null) {
            redoBtn.setVisibility(editVis);
        }
        if (checkBtn != null) {
            checkBtn.setVisibility(editVis);
        }
        if (eyeBtn != null) {
            eyeBtn.setVisibility(viewVis);
        }
        if (deleteBtn != null) {
            deleteBtn.setVisibility(viewVis);
        }
    }

    @Override
    public void onBackPressed() {
        if (editingState) {
            saveOnLeaveEditing();
            leaveEditing();
            return;
        }
        finishWithSave();
    }

    // ---------------- 文本变化 / 行末时间戳 ----------------

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        removedChar = (count > 0 && start < s.length()) ? s.charAt(start) : 0;
        if (!restoring && editor != null) {
            int selection = Selection.getSelectionStart(editor.getText());
            pendingBefore = new Snapshot(s.toString(), lineTimes, selection);
        }
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        if (restoring || editor == null) {
            return;
        }
        int lineCount = countNewlines(s, s.length()) + 1;

        if (count == 1 && before == 0 && start < s.length() && s.charAt(start) == '\n') {
            // 按回车：给刚写完的这一行盖当前时间，新行时间戳为空
            int logical = countNewlines(s, start);
            int lineStart = 0;
            for (int i = start - 1; i >= 0; i--) {
                if (s.charAt(i) == '\n') {
                    lineStart = i + 1;
                    break;
                }
            }
            String lineText = s.subSequence(lineStart, start).toString();
            while (lineTimes.size() <= logical) {
                lineTimes.add("");
            }
            lineTimes.add(logical + 1, "");
            String existing = lineTimes.get(logical);
            String nowStamp = EntryStore.formatTime(new Date());
            if (logical == 0 && lineText.trim().isEmpty()) {
                // 第一行什么都没写就按回车：首行直接变成当前时间作为标题（不重复画右侧时间）
                enterOnEmptyFirstLine = true;
            } else if (!lineText.trim().isEmpty() && (existing == null || existing.isEmpty())) {
                lineTimes.set(logical, nowStamp);
            }
            enterJustPressed = true;
        } else if (before == 1 && count == 0 && removedChar == '\n') {
            // 删除换行（合并两行）：丢掉下面那行的时间戳
            int logical = countNewlines(s, start);
            if (logical + 1 < lineTimes.size()) {
                lineTimes.remove(logical + 1);
            }
        }

        while (lineTimes.size() < lineCount) {
            lineTimes.add("");
        }
        while (lineTimes.size() > lineCount) {
            lineTimes.remove(lineTimes.size() - 1);
        }
        editor.setLineTimes(lineTimes);
    }

    @Override
    public void afterTextChanged(Editable s) {
        if (restoring || editor == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (pendingBefore != null) {
            if (now - lastUndoPushAt > UNDO_COALESCE_MS) {
                undoStack.add(pendingBefore);
                if (undoStack.size() > 100) {
                    undoStack.remove(0);
                }
            }
            lastUndoPushAt = now;
            pendingBefore = null;
        }
        redoStack.clear();
        updateUndoButtons();

        if (enterOnEmptyFirstLine) {
            enterOnEmptyFirstLine = false;
            // 把空首行替换成当前日期（标题，只要 yyyy-MM-dd），光标落在第二行开头；右侧不重复显示时间
            String stamp = EntryStore.formatDate(new Date());
            restoring = true;
            editor.setText(stamp + "\n");
            lineTimes.clear();
            lineTimes.add("");
            lineTimes.add("");
            editor.setLineTimes(lineTimes);
            editor.setSelection(editor.getText().length());
            restoring = false;
        }

        dirty = true;
        if (enterJustPressed) {
            enterJustPressed = false;
            handler.removeCallbacks(this);
            persistRealtime();
        } else {
            scheduleSave();
        }
    }

    private static int countNewlines(CharSequence s, int end) {
        int count = 0;
        int limit = Math.min(end, s.length());
        for (int i = 0; i < limit; i++) {
            if (s.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    // ---------------- 撤销 / 重做 ----------------

    private Snapshot captureCurrent() {
        return new Snapshot(editor.getText().toString(), lineTimes, editor.getSelectionStart());
    }

    private void pushStack(ArrayList<Snapshot> stack, Snapshot state) {
        stack.add(state);
        if (stack.size() > 100) {
            stack.remove(0);
        }
    }

    private void applySnapshot(Snapshot snapshot) {
        restoring = true;
        editor.setText(snapshot.text);
        lineTimes.clear();
        lineTimes.addAll(snapshot.lineTimes);
        int lineCount = EntryStore.linesOf(snapshot.text).size();
        while (lineTimes.size() < lineCount) {
            lineTimes.add("");
        }
        while (lineTimes.size() > lineCount) {
            lineTimes.remove(lineTimes.size() - 1);
        }
        editor.setLineTimes(lineTimes);
        int pos = Math.max(0, Math.min(snapshot.selection, editor.getText().length()));
        editor.setSelection(pos);
        restoring = false;
        updateUndoButtons();
        dirty = true;
        scheduleSave();
    }

    private void undo() {
        if (undoStack.isEmpty()) {
            return;
        }
        Snapshot current = captureCurrent();
        Snapshot previous = undoStack.remove(undoStack.size() - 1);
        pushStack(redoStack, current);
        applySnapshot(previous);
    }

    private void redo() {
        if (redoStack.isEmpty()) {
            return;
        }
        Snapshot current = captureCurrent();
        Snapshot next = redoStack.remove(redoStack.size() - 1);
        pushStack(undoStack, current);
        applySnapshot(next);
    }

    private void updateUndoButtons() {
        if (undoIcon != null) {
            undoIcon.setImageTintList(ColorStateList.valueOf(headerColor(!undoStack.isEmpty())));
        }
        if (redoIcon != null) {
            redoIcon.setImageTintList(ColorStateList.valueOf(headerColor(!redoStack.isEmpty())));
        }
    }

    // ---------------- 保存 ----------------

    private void scheduleSave() {
        handler.removeCallbacks(this);
        handler.postDelayed(this, SAVE_DEBOUNCE_MS);
    }

    /**
     * 实时落盘（不退出）：新笔记首次保存时创建条目并盖上当前时间，之后更新同一条；
     * 保存失败则写入草稿文件防止丢失。
     */
    private boolean persistRealtime() {
        if (editor == null) {
            return true;
        }
        String text = editor.getText().toString();
        List<String> times = new ArrayList<>(lineTimes);

        if (text.trim().isEmpty()) {
            // 空内容不创建/不覆盖已有笔记
            return true;
        }

        String now = EntryStore.formatTime(new Date());
        if (entryIndex < 0 || entryIndex >= entries.size()) {
            EntryStore.Entry created = new EntryStore.Entry(text, now, times);
            created.updateTime = now;
            entries.add(created);
            entryIndex = entries.size() - 1;
        } else {
            EntryStore.Entry entry = entries.get(entryIndex);
            boolean changed = entry.text == null ? !text.isEmpty() : !entry.text.equals(text);
            boolean timesChanged = !sameLineTimes(entry.lineTimes, times);
            entry.text = text;
            entry.lineTimes = times;
            if (entry.time == null) {
                entry.time = now;
            }
            if (changed || timesChanged) {
                entry.updateTime = now; // 内容或行末时间变化才算更新
            }
        }

        if (store.save(entries)) {
            store.clearDraft();
            dirty = false;
            return true;
        }
        String entryTime = (entryIndex >= 0 && entryIndex < entries.size())
                ? entries.get(entryIndex).time : null;
        String entryUpdate = (entryIndex >= 0 && entryIndex < entries.size())
                ? entries.get(entryIndex).getUpdateTime() : null;
        store.saveDraft(entryIndex, text, entryTime, entryUpdate, times);
        Toast.makeText(this, "保存失败，已存为草稿", Toast.LENGTH_SHORT).show();
        return false;
    }

    private static boolean sameLineTimes(List<String> a, List<String> b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            String x = a.get(i);
            String y = b.get(i);
            if (x == null ? y != null : !x.equals(y)) {
                return false;
            }
        }
        return true;
    }

    private void onSaveClicked() {
        handler.removeCallbacks(this);
        if (editor.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, "写点内容再保存", Toast.LENGTH_SHORT).show();
            return;
        }
        if (persistRealtime()) {
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
        }
        // 保存后收起键盘并回到非编辑态，不退出页面
        leaveEditing();
    }

    private void leaveEditing() {
        if (editor != null) {
            lastSelection = editor.getSelectionStart();
            if (lastSelection < 0) {
                lastSelection = 0;
            }
            editor.clearFocus();
        }
        hideKeyboard();
        setEditingState(false);
    }

    private void finishWithSave() {
        if (finishedSaving) {
            finish();
            return;
        }
        finishedSaving = true;
        handler.removeCallbacks(this);
        String text = editor.getText().toString();
        if (!text.trim().isEmpty() || dirty) {
            persistRealtime();
        }
        finish();
    }

    private void toggleListTime() {
        boolean next = !getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(EntryStore.KEY_SHOW_TIME, true);
        getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(EntryStore.KEY_SHOW_TIME, next)
                .apply();
        showLineTimes = next;
        if (eyeIcon != null) {
            eyeIcon.setImageTintList(ColorStateList.valueOf(next ? COLOR_TEXT : COLOR_GHOST));
        }
        if (editor != null) {
            editor.setShowTimes(next);
        }
        Toast.makeText(this, next ? "已显示时间" : "已隐藏时间", Toast.LENGTH_SHORT).show();
    }

    private void confirmDelete() {
        if (entryIndex < 0 || entryIndex >= entries.size()) {
            finish();
            return;
        }
        String current = editor.getText().toString();
        String preview = current.length() > 40 ? current.substring(0, 40) + "…" : current;
        new AlertDialog.Builder(this)
                .setTitle("删除这篇笔记？")
                .setMessage(preview)
                .setPositiveButton("删除", (dialog, which) -> {
                    handler.removeCallbacks(this);
                    if (entryIndex >= 0 && entryIndex < entries.size()) {
                        entries.remove(entryIndex);
                        if (!store.save(entries)) {
                            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
                        } else {
                            store.clearDraft();
                        }
                    }
                    finishedSaving = true;
                    finish();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 切到后台 / 被系统回收前，立即落盘
        if (!finishedSaving && editor != null
                && !editor.getText().toString().trim().isEmpty()) {
            handler.removeCallbacks(this);
            persistRealtime();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(this);
        super.onDestroy();
    }
}
