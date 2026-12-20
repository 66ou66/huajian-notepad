package com.huajian.notepad;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 花笺便签（Android 版）：
 * 单篇记录列表 + 底部输入框，点「记下」在条目右侧盖当前时间；
 * 点条目可改字（时间不变），长按删除；数据存本地 JSON。
 */
public class MainActivity extends Activity {

    private static final int COLOR_BG = 0xFF1A1917;
    private static final int COLOR_BAR = 0xFF222120;
    private static final int COLOR_FIELD = 0xFF2C2A27;
    private static final int COLOR_DIVIDER = 0xFF262421;
    private static final int COLOR_TEXT = 0xFFE5E1DA;
    private static final int COLOR_TEXT_SOFT = 0xFFB5B1A8;
    private static final int COLOR_TIME = 0xFF928F87;
    private static final int COLOR_GHOST = 0xFF706D67;
    private static final int COLOR_ACCENT = 0xFF4FAA70;
    private static final int COLOR_ACCENT_PRESSED = 0xFF3A7A52;
    private static final int COLOR_ACCENT_TEXT = 0xFF14231A;

    private EntryStore store;
    private final List<EntryStore.Entry> entries = new ArrayList<>();
    private ScrollView scrollView;
    private LinearLayout entriesContainer;
    private TextView emptyView;
    private EditText input;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(COLOR_BG);
        window.setNavigationBarColor(COLOR_BG);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        store = new EntryStore(new File(getFilesDir(), "entries.json"));
        entries.addAll(store.load());

        setContentView(buildRoot());
        renderEntries(false);
        scrollToBottom();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedDrawable(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private StateListDrawable accentButtonDrawable() {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] { android.R.attr.state_pressed }, roundedDrawable(COLOR_ACCENT_PRESSED, 14));
        states.addState(new int[0], roundedDrawable(COLOR_ACCENT, 14));
        return states;
    }

    private View buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        TextView header = new TextView(this);
        header.setText(R.string.app_name);
        header.setTextColor(COLOR_TEXT_SOFT);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        header.setLetterSpacing(0.04f);
        header.setPadding(dp(20), dp(14), dp(20), dp(10));
        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_DIVIDER);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        root.addView(scrollView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        entriesContainer = new LinearLayout(this);
        entriesContainer.setOrientation(LinearLayout.VERTICAL);
        entriesContainer.setPadding(dp(20), dp(4), dp(20), dp(12));
        scrollView.addView(
                entriesContainer,
                new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        emptyView = new TextView(this);
        emptyView.setText("还没有记录\n在下面写一条，点「记下」就会盖上时间");
        emptyView.setTextColor(COLOR_GHOST);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(dp(4), 1f);
        emptyView.setPadding(dp(20), dp(140), dp(20), dp(20));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.BOTTOM | Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(COLOR_BAR);
        bar.setPadding(dp(14), dp(10), dp(14), dp(10));

        input = new EditText(this);
        input.setHint("写点什么……");
        input.setHintTextColor(COLOR_GHOST);
        input.setTextColor(COLOR_TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        input.setBackground(roundedDrawable(COLOR_FIELD, 14));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        input.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        input.setMinLines(1);
        input.setMaxLines(4);
        input.setHighlightColor(0x334FAA70);
        bar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button addButton = new Button(this);
        addButton.setText("记下");
        addButton.setAllCaps(false);
        addButton.setTextColor(COLOR_ACCENT_TEXT);
        addButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        addButton.setTypeface(Typeface.DEFAULT_BOLD);
        addButton.setBackground(accentButtonDrawable());
        addButton.setPadding(dp(20), dp(11), dp(20), dp(11));
        addButton.setMinHeight(0);
        addButton.setMinWidth(0);
        addButton.setStateListAnimator(null);
        addButton.setOnClickListener(v -> onAddClicked());
        LinearLayout.LayoutParams addLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.leftMargin = dp(10);
        addLp.gravity = Gravity.BOTTOM;
        bar.addView(addButton, addLp);

        root.addView(
                bar,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return root;
    }

    private void renderEntries(boolean keepScroll) {
        int previousScrollY = scrollView.getScrollY();
        entriesContainer.removeAllViews();

        if (entries.isEmpty()) {
            entriesContainer.addView(emptyView);
            return;
        }

        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);

        for (int i = 0; i < entries.size(); i++) {
            final int index = i;
            EntryStore.Entry entry = entries.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(13), 0, dp(13));
            row.setBaselineAligned(false);
            if (ripple.resourceId != 0) {
                row.setBackgroundResource(ripple.resourceId);
            }
            row.setClickable(true);
            row.setFocusable(true);

            TextView textView = new TextView(this);
            textView.setText(entry.text);
            textView.setTextColor(COLOR_TEXT);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            textView.setLineSpacing(dp(4), 1f);
            row.addView(
                    textView,
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView timeView = new TextView(this);
            timeView.setText(entry.time == null ? "" : entry.time);
            timeView.setTextColor(COLOR_TIME);
            timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            timeView.setTypeface(Typeface.MONOSPACE);
            timeView.setSingleLine(true);
            timeView.setGravity(Gravity.BOTTOM | Gravity.END);
            LinearLayout.LayoutParams timeLp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.leftMargin = dp(14);
            timeLp.gravity = Gravity.BOTTOM;
            row.addView(timeView, timeLp);

            row.setOnClickListener(v -> showEditDialog(index));
            row.setOnLongClickListener(
                    v -> {
                        showDeleteDialog(index);
                        return true;
                    });

            entriesContainer.addView(row);
        }

        if (keepScroll) {
            final int targetY = previousScrollY;
            scrollView.post(() -> scrollView.scrollTo(0, targetY));
        }
    }

    private void scrollToBottom() {
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    private boolean persist() {
        boolean ok = store.save(entries);
        if (!ok) {
            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
        }
        return ok;
    }

    private void onAddClicked() {
        String text = input.getText().toString();
        if (text.trim().isEmpty()) {
            Toast.makeText(this, "写点内容再记下", Toast.LENGTH_SHORT).show();
            return;
        }
        entries.add(new EntryStore.Entry(text, EntryStore.formatTime(new Date())));
        persist();
        input.setText("");
        input.requestFocus();
        renderEntries(false);
        scrollToBottom();
    }

    private void showEditDialog(final int index) {
        if (index < 0 || index >= entries.size()) {
            return;
        }
        final EntryStore.Entry entry = entries.get(index);

        final EditText edit = new EditText(this);
        edit.setText(entry.text);
        edit.setSelection(edit.getText().length());
        edit.setTextColor(COLOR_TEXT);
        edit.setHintTextColor(COLOR_GHOST);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        edit.setBackground(roundedDrawable(COLOR_FIELD, 12));
        edit.setPadding(dp(12), dp(10), dp(12), dp(10));
        edit.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edit.setMinLines(2);
        edit.setMaxLines(6);
        edit.setHighlightColor(0x334FAA70);

        FrameLayout container = new FrameLayout(this);
        container.setPadding(dp(20), dp(8), dp(20), 0);
        container.addView(
                edit,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("修改记录")
                .setView(container)
                .setPositiveButton(
                        "保存",
                        (dialog, which) -> {
                            String updated = edit.getText().toString();
                            if (updated.trim().isEmpty()) {
                                Toast.makeText(this, "内容不能为空", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            entry.text = updated;
                            persist();
                            renderEntries(true);
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeleteDialog(final int index) {
        if (index < 0 || index >= entries.size()) {
            return;
        }
        final EntryStore.Entry entry = entries.get(index);
        String preview = entry.text.length() > 40 ? entry.text.substring(0, 40) + "…" : entry.text;

        new AlertDialog.Builder(this)
                .setTitle("删除这条记录？")
                .setMessage(preview)
                .setPositiveButton(
                        "删除",
                        (dialog, which) -> {
                            if (index >= 0 && index < entries.size()) {
                                entries.remove(index);
                                persist();
                                renderEntries(true);
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }
}