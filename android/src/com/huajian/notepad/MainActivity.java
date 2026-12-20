package com.huajian.notepad;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 花笺便签（Android 版）笔记列表：
 * 顶栏「分类▸ / N篇笔记 + 搜索 + 排序」、列表项「加粗标题 + 灰色摘要 + 时间标签」、
 * 右下角悬浮「+」新建笔记；点笔记进入编辑页（首行作标题，其余作正文）。
 */
public class MainActivity extends Activity implements TextWatcher {

    private static final int COLOR_BG = 0xFF000000;
    private static final int COLOR_FIELD = 0xFF1C1C1C;
    private static final int COLOR_DIVIDER = 0xFF1F1F1F;
    private static final int COLOR_TEXT = 0xFFF2F2F2;
    private static final int COLOR_TEXT_SOFT = 0xFFBDBDBD;
    private static final int COLOR_TIME = 0xFF9A9A9A;
    private static final int COLOR_GHOST = 0xFF6E6E6E;
    private static final int COLOR_ACCENT = 0xFFFFFFFF;
    private static final int COLOR_ACCENT_PRESSED = 0xFFCFCFCF;
    private static final int COLOR_ACCENT_TEXT = 0xFF000000;
    private static final int COLOR_CHIP_BG = 0xFF1C1C1C;
    private static final int COLOR_RIPPLE = 0x33FFFFFF;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_TODAY = 1;
    private static final int FILTER_WEEK = 2;
    private static final int FILTER_MONTH = 3;
    private static final String[] FILTER_TITLES = {"全部", "今天", "近7天", "本月"};

    private static final int SORT_UPDATED_DESC = 0;
    private static final int SORT_UPDATED_ASC = 1;
    private static final int SORT_CREATED_DESC = 2;
    private static final int SORT_CREATED_ASC = 3;
    private static final int SORT_TITLE_ASC = 4;
    private static final String[] SORT_TITLES = {
        "更新时间：新→旧", "更新时间：旧→新",
        "创建时间：新→旧", "创建时间：旧→新",
        "标题：A→Z"
    };

    private EntryStore store;
    private final List<EntryStore.Entry> entries = new ArrayList<>();

    private int filter = FILTER_ALL;
    private int sort = SORT_UPDATED_DESC;
    private String query = "";
    private boolean showTime = true;

    private ScrollView scrollView;
    private LinearLayout entriesContainer;
    private TextView emptyView;
    private LinearLayout searchBar;
    private EditText searchInput;
    private TextView titleView;
    private TextView subtitleView;
    private ImageView eyeIcon;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(COLOR_BG);
        window.setNavigationBarColor(COLOR_BG);

        store = new EntryStore(new File(getFilesDir(), "entries.json"));
        entries.addAll(store.load());
        showTime = getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(EntryStore.KEY_SHOW_TIME, true);

        setContentView(buildRoot());
        renderList(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean latestShowTime = getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(EntryStore.KEY_SHOW_TIME, true);
        List<EntryStore.Entry> latest = store.load();
        if (!sameTexts(latest, entries)) {
            entries.clear();
            entries.addAll(latest);
            showTime = latestShowTime;
            renderList(true);
        } else if (latestShowTime != showTime) {
            showTime = latestShowTime;
            renderList(true);
        }
    }

    private boolean sameTexts(List<EntryStore.Entry> a, List<EntryStore.Entry> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            String ta = a.get(i).text;
            String tb = b.get(i).text;
            if (ta == null ? tb != null : !ta.equals(tb)) {
                return false;
            }
            String ma = a.get(i).time;
            String mb = b.get(i).time;
            if (ma == null ? mb != null : !ma.equals(mb)) {
                return false;
            }
            String ua = a.get(i).updateTime;
            String ub = b.get(i).updateTime;
            if (ua == null ? ub != null : !ua.equals(ub)) {
                return false;
            }
        }
        return true;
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

    private RippleDrawable rippleCircle() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(COLOR_RIPPLE), null, mask);
    }

    private RippleDrawable rippleBox(int radiusDp) {
        GradientDrawable mask = roundedDrawable(0xFFFFFFFF, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(COLOR_RIPPLE), null, mask);
    }

    private ImageView iconView(int iconRes, int sizeDp, int tint) {
        ImageView view = new ImageView(this);
        view.setImageResource(iconRes);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return view;
    }

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(COLOR_BG);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(
                content,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content.addView(buildTopBar());
        content.addView(buildSearchBar());
        content.addView(buildListArea(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 右下角悬浮「+」按钮
        FrameLayout fab = new FrameLayout(this);
        StateListDrawable fabBg = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.OVAL);
        pressed.setColor(COLOR_ACCENT_PRESSED);
        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.OVAL);
        normal.setColor(COLOR_ACCENT);
        fabBg.addState(new int[] {android.R.attr.state_pressed}, pressed);
        fabBg.addState(new int[0], normal);
        fab.setBackground(fabBg);
        fab.setElevation(dp(6));
        fab.setClickable(true);
        fab.setFocusable(true);
        fab.setContentDescription("新建笔记");
        ImageView plus = iconView(R.drawable.ic_plus, dp(26), COLOR_ACCENT_TEXT);
        FrameLayout.LayoutParams plusLp = new FrameLayout.LayoutParams(dp(26), dp(26));
        plusLp.gravity = Gravity.CENTER;
        fab.addView(plus, plusLp);
        fab.setOnClickListener(v -> openEditor(-1));
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(dp(58), dp(58));
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.rightMargin = dp(18);
        fabLp.bottomMargin = dp(28);
        root.addView(fab, fabLp);

        return root;
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(12), dp(8), dp(10));

        // 左侧：图标 + 「分类▸」+ 篇数
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setGravity(Gravity.CENTER_VERTICAL);
        group.setClickable(true);
        group.setFocusable(true);
        group.setBackground(rippleBox(12));
        group.setContentDescription("切换分类");
        group.setOnClickListener(v -> showFilterMenu(group));

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setBackground(roundedDrawable(COLOR_FIELD, 12));
        ImageView noteIcon = iconView(R.drawable.ic_note, dp(24), COLOR_TEXT);
        FrameLayout.LayoutParams noteLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        noteLp.gravity = Gravity.CENTER;
        iconWrap.addView(noteIcon, noteLp);
        group.addView(iconWrap, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textsLp.leftMargin = dp(12);
        group.addView(texts, textsLp);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        titleView = new TextView(this);
        titleView.setText(FILTER_TITLES[filter]);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(titleView);

        ImageView arrow = iconView(R.drawable.ic_triangle_right, dp(12), COLOR_TEXT);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(12), dp(12));
        arrowLp.leftMargin = dp(6);
        titleRow.addView(arrow, arrowLp);
        texts.addView(titleRow);

        subtitleView = new TextView(this);
        subtitleView.setTextColor(COLOR_TIME);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitleView.setPadding(0, dp(2), 0, 0);
        texts.addView(subtitleView);

        LinearLayout.LayoutParams groupLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(group, groupLp);

        // 列表时间显示开关（眼睛：亮=显示，灰=隐藏）
        FrameLayout eyeBtn = new FrameLayout(this);
        eyeBtn.setClickable(true);
        eyeBtn.setFocusable(true);
        eyeBtn.setBackground(rippleCircle());
        eyeBtn.setContentDescription("切换列表时间显示");
        eyeIcon = iconView(R.drawable.ic_eye, dp(24), showTime ? COLOR_TEXT : COLOR_TIME);
        FrameLayout.LayoutParams eyeLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        eyeLp.gravity = Gravity.CENTER;
        eyeBtn.addView(eyeIcon, eyeLp);
        eyeBtn.setOnClickListener(v -> toggleListTime());
        bar.addView(eyeBtn, new LinearLayout.LayoutParams(dp(42), dp(46)));

        // 搜索按钮
        FrameLayout searchBtn = new FrameLayout(this);
        searchBtn.setClickable(true);
        searchBtn.setFocusable(true);
        searchBtn.setBackground(rippleCircle());
        searchBtn.setContentDescription("搜索笔记");
        ImageView searchIcon = iconView(R.drawable.ic_search, dp(24), COLOR_TEXT);
        FrameLayout.LayoutParams searchLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        searchLp.gravity = Gravity.CENTER;
        searchBtn.addView(searchIcon, searchLp);
        searchBtn.setOnClickListener(v -> toggleSearch());
        bar.addView(searchBtn, new LinearLayout.LayoutParams(dp(46), dp(46)));

        // 排序按钮
        FrameLayout sortBtn = new FrameLayout(this);
        sortBtn.setClickable(true);
        sortBtn.setFocusable(true);
        sortBtn.setBackground(rippleCircle());
        sortBtn.setContentDescription("排序");
        ImageView sortIcon = iconView(R.drawable.ic_sort, dp(24), COLOR_TEXT);
        FrameLayout.LayoutParams sortLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        sortLp.gravity = Gravity.CENTER;
        sortBtn.addView(sortIcon, sortLp);
        sortBtn.setOnClickListener(this::showSortMenu);
        bar.addView(sortBtn, new LinearLayout.LayoutParams(dp(46), dp(46)));

        return bar;
    }

    private View buildSearchBar() {
        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackground(roundedDrawable(COLOR_FIELD, 14));
        searchBar.setVisibility(View.GONE);

        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapLp.leftMargin = dp(16);
        wrapLp.rightMargin = dp(16);
        wrapLp.bottomMargin = dp(8);
        searchBar.setLayoutParams(wrapLp);
        searchBar.setPadding(dp(12), 0, dp(4), 0);

        ImageView glass = iconView(R.drawable.ic_search, dp(18), COLOR_GHOST);
        searchBar.addView(glass, new LinearLayout.LayoutParams(dp(18), dp(18)));

        searchInput = new EditText(this);
        searchInput.setHint("搜索笔记…");
        searchInput.setHintTextColor(COLOR_GHOST);
        searchInput.setTextColor(COLOR_TEXT);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setPadding(dp(8), dp(11), dp(8), dp(11));
        searchInput.setHighlightColor(0x40FFFFFF);
        searchInput.addTextChangedListener(this);
        searchBar.addView(searchInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout clearBtn = new FrameLayout(this);
        clearBtn.setClickable(true);
        clearBtn.setFocusable(true);
        clearBtn.setBackground(rippleCircle());
        clearBtn.setContentDescription("清空搜索");
        ImageView clearIcon = iconView(R.drawable.ic_close, dp(18), COLOR_TIME);
        FrameLayout.LayoutParams clearLp = new FrameLayout.LayoutParams(dp(18), dp(18));
        clearLp.gravity = Gravity.CENTER;
        clearBtn.addView(clearIcon, clearLp);
        clearBtn.setOnClickListener(v -> {
            searchInput.setText("");
            searchInput.clearFocus();
        });
        searchBar.addView(clearBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        return searchBar;
    }

    private View buildListArea() {
        FrameLayout listArea = new FrameLayout(this);

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        listArea.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        entriesContainer = new LinearLayout(this);
        entriesContainer.setOrientation(LinearLayout.VERTICAL);
        entriesContainer.setPadding(dp(20), dp(2), dp(20), dp(110));
        scrollView.addView(entriesContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        emptyView = new TextView(this);
        emptyView.setTextColor(COLOR_GHOST);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(dp(4), 1f);
        emptyView.setVisibility(View.GONE);
        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyLp.gravity = Gravity.CENTER;
        emptyLp.leftMargin = dp(32);
        emptyLp.rightMargin = dp(32);
        listArea.addView(emptyView, emptyLp);

        return listArea;
    }

    private void toggleSearch() {
        boolean show = searchBar.getVisibility() != View.VISIBLE;
        searchBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            searchInput.requestFocus();
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } else {
            if (searchInput.getText().length() > 0) {
                searchInput.setText("");
            }
            searchInput.clearFocus();
        }
    }

    private void onSearchCleared() {
        if (searchInput != null && searchInput.getText().length() > 0) {
            searchInput.setText("");
        }
    }

    private void toggleListTime() {
        showTime = !showTime;
        getSharedPreferences(EntryStore.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(EntryStore.KEY_SHOW_TIME, showTime)
                .apply();
        if (eyeIcon != null) {
            eyeIcon.setImageTintList(ColorStateList.valueOf(showTime ? COLOR_TEXT : COLOR_TIME));
        }
        renderList(true);
    }

    private void showFilterMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (int i = 0; i < FILTER_TITLES.length; i++) {
            menu.getMenu().add(0, i, i, FILTER_TITLES[i]).setCheckable(true).setChecked(i == filter);
        }
        menu.getMenu().setGroupCheckable(0, true, true);
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id != filter) {
                filter = id;
                titleView.setText(FILTER_TITLES[filter]);
                renderList(false);
            }
            return true;
        });
        menu.show();
    }

    private void showSortMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (int i = 0; i < SORT_TITLES.length; i++) {
            menu.getMenu().add(0, i, i, SORT_TITLES[i]).setCheckable(true).setChecked(i == sort);
        }
        menu.getMenu().setGroupCheckable(0, true, true);
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id != sort) {
                sort = id;
                renderList(false);
            }
            return true;
        });
        menu.show();
    }

    private void openEditor(int entryIndex) {
        Intent intent = new Intent(this, EditActivity.class);
        intent.putExtra(EditActivity.EXTRA_ENTRY_INDEX, entryIndex);
        startActivity(intent);
    }

    private SimpleDateFormat timeFormat() {
        return new SimpleDateFormat(EntryStore.TIME_PATTERN, Locale.getDefault());
    }

    private Date parseTime(String time) {
        if (time == null || time.trim().isEmpty()) {
            return null;
        }
        try {
            return timeFormat().parse(time.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean matchesFilter(EntryStore.Entry entry) {
        if (filter == FILTER_ALL) {
            return true;
        }
        Date date = parseTime(entry.time);
        if (date == null) {
            return false;
        }
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTime(date);
        if (filter == FILTER_TODAY) {
            return now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                    && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR);
        }
        if (filter == FILTER_WEEK) {
            long diff = now.getTimeInMillis() - then.getTimeInMillis();
            return diff >= 0 && diff <= 7L * 24L * 60L * 60L * 1000L;
        }
        // FILTER_MONTH
        return now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.MONTH) == then.get(Calendar.MONTH);
    }

    private boolean matchesQuery(EntryStore.Entry entry) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.getDefault());
        if (q.isEmpty()) {
            return true;
        }
        String text = entry.text == null ? "" : entry.text.toLowerCase(Locale.getDefault());
        return text.contains(q);
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {}

    @Override
    public void afterTextChanged(Editable s) {
        query = s.toString();
        renderList(false);
    }

    private void renderList(boolean keepScroll) {
        int previousScrollY = scrollView.getScrollY();
        entriesContainer.removeAllViews();

        List<NoteRow> rows = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            EntryStore.Entry entry = entries.get(i);
            if (!matchesFilter(entry) || !matchesQuery(entry)) {
                continue;
            }
            String[] parts = EntryStore.splitTitleBody(entry.text);
            rows.add(new NoteRow(i, entry, parts[0], parts[1]));
        }

        if (sort == SORT_UPDATED_ASC) {
            rows.sort((a, b) -> Long.compare(updatedValue(a.entry), updatedValue(b.entry)));
        } else if (sort == SORT_CREATED_DESC) {
            rows.sort((a, b) -> Long.compare(createdValue(b.entry), createdValue(a.entry)));
        } else if (sort == SORT_CREATED_ASC) {
            rows.sort((a, b) -> Long.compare(createdValue(a.entry), createdValue(b.entry)));
        } else if (sort == SORT_TITLE_ASC) {
            rows.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        } else {
            rows.sort((a, b) -> Long.compare(updatedValue(b.entry), updatedValue(a.entry)));
        }

        subtitleView.setText(rows.size() + "篇笔记");

        if (rows.isEmpty()) {
            if (entries.isEmpty()) {
                emptyView.setText("还没有笔记\n点右下角 + 新建一条");
            } else if (!query.trim().isEmpty()) {
                emptyView.setText("没有找到「" + query.trim() + "」相关的笔记");
            } else {
                emptyView.setText("这个分类下还没有笔记");
            }
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
            for (int i = 0; i < rows.size(); i++) {
                NoteRow row = rows.get(i);
                addRowView(row, i < rows.size() - 1);
            }
        }

        if (keepScroll) {
            final int targetY = previousScrollY;
            scrollView.post(() -> scrollView.scrollTo(0, targetY));
        }
    }

    private long createdValue(EntryStore.Entry entry) {
        Date date = parseTime(entry.time);
        return date == null ? Long.MIN_VALUE : date.getTime();
    }

    private long updatedValue(EntryStore.Entry entry) {
        Date date = parseTime(entry.getUpdateTime());
        return date == null ? Long.MIN_VALUE : date.getTime();
    }

    private void addRowView(final NoteRow row, boolean showDivider) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setClickable(true);
        item.setFocusable(true);
        item.setBackground(rippleBox(10));
        item.setPadding(dp(2), dp(14), dp(2), dp(12));
        item.setContentDescription(row.title);

        TextView titleView = new TextView(this);
        titleView.setText(row.title);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setLineSpacing(dp(2), 1f);
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        item.addView(titleView);

        if (!row.body.isEmpty()) {
            TextView bodyView = new TextView(this);
            bodyView.setText(row.body.replace('\n', ' '));
            bodyView.setTextColor(COLOR_TIME);
            bodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            bodyView.setLineSpacing(dp(3), 1f);
            bodyView.setMaxLines(2);
            bodyView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyLp.topMargin = dp(5);
            item.addView(bodyView, bodyLp);
        }

        String label = row.entry.time == null ? "" : row.entry.time.trim();
        if (showTime && !label.isEmpty()) {
            TextView timeView = new TextView(this);
            timeView.setText(label);
            timeView.setTextColor(COLOR_TIME);
            timeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            timeView.setSingleLine(true);
            timeView.setGravity(Gravity.END);
            LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.topMargin = dp(4);
            item.addView(timeView, timeLp);
        }

        item.setOnClickListener(v -> openEditor(row.index));
        entriesContainer.addView(item, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (showDivider) {
            View divider = new View(this);
            divider.setBackgroundColor(COLOR_DIVIDER);
            LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            dividerLp.leftMargin = dp(2);
            dividerLp.rightMargin = dp(2);
            entriesContainer.addView(divider, dividerLp);
        }
    }

    @Override
    public void onBackPressed() {
        if (searchBar != null && searchBar.getVisibility() == View.VISIBLE) {
            toggleSearch();
            return;
        }
        super.onBackPressed();
    }
}
