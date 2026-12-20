package com.huajian.notepad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.List;

/**
 * 纯文本多行编辑器：每行右侧可叠加显示灰色时间戳（不进入正文文本）。
 */
public class LineTimeEditText extends EditText {

    private static final int COLOR_TIME = 0xFF9A9A9A;
    private static final int COLOR_BG = 0xFF000000;

    private final List<String> lineTimes = new ArrayList<>();
    private boolean showTimes = true;
    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint();
    private float timeTextPx;

    public LineTimeEditText(Context context) {
        super(context);
        init();
    }

    public LineTimeEditText(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LineTimeEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        timeTextPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics());
        timePaint.setColor(COLOR_TIME);
        timePaint.setTextAlign(Paint.Align.RIGHT);
        timePaint.setTextSize(timeTextPx);
        bgPaint.setColor(COLOR_BG);
    }

    public void setLineTimes(List<String> times) {
        lineTimes.clear();
        if (times != null) {
            lineTimes.addAll(times);
        }
        invalidate();
    }

    public List<String> getLineTimes() {
        return lineTimes;
    }

    public void setShowTimes(boolean show) {
        this.showTimes = show;
        invalidate();
    }

    public boolean isShowTimes() {
        return showTimes;
    }

    public List<String> getLineTimesCopy() {
        return new ArrayList<>(lineTimes);
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter);
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Layout layout = getLayout();
        if (layout == null || !showTimes) {
            return;
        }
        CharSequence text = getText();
        int n = text.length();
        int right = getWidth() - Math.round(timeTextPx * 0.6f);
        int padTop = getExtendedPaddingTop();
        int scrollY = getScrollY();
        float pad = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 4, getResources().getDisplayMetrics());

        int logical = 0;
        int lineStart = 0;
        for (int i = 0; i <= n; i++) {
            boolean lineEnd = (i == n) || text.charAt(i) == '\n';
            if (!lineEnd) {
                continue;
            }
            if (logical < lineTimes.size()) {
                String t = lineTimes.get(logical);
                if (t != null && !t.isEmpty()) {
                    int visual;
                    if (i > lineStart) {
                        visual = layout.getLineForOffset(i - 1);
                    } else {
                        visual = layout.getLineForOffset(Math.min(lineStart, Math.max(0, n - 1)));
                    }
                    float down = TypedValue.applyDimension(
                            TypedValue.COMPLEX_UNIT_DIP, 5, getResources().getDisplayMetrics());
                    float baseline = padTop + layout.getLineBaseline(visual) - scrollY + down;
                    float textWidth = timePaint.measureText(t);
                    if (baseline > -timeTextPx && baseline < getHeight() + timeTextPx) {
                        canvas.drawRect(
                                right - textWidth - pad,
                                baseline - timeTextPx,
                                right + pad,
                                baseline + pad,
                                bgPaint);
                        canvas.drawText(t, right, baseline, timePaint);
                    }
                }
            }
            logical++;
            lineStart = i + 1;
        }
    }
}
