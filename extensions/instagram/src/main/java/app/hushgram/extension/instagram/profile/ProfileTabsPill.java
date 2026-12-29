/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.profile;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import app.hushgram.extension.instagram.feed.FrostedBackdrop;
import app.hushgram.extension.instagram.settings.FamilyNames;

/**
 * A profile's tabs as a glass pill under its top bar, while Instagram's own are scrolled away
 * ({@link ProfileCover}). It draws Instagram's icons, and a tap on one is a tap on Instagram's own tab.
 */
@SuppressLint("ViewConstructor")
final class ProfileTabsPill extends View {
    static final int TALL_DP = 46;
    static final int SIDE_DP = 16;
    /** The widest it gets, on a foldable or a tablet, where its tabs would end up a hand apart. */
    static final int WIDEST_DP = 440;
    static final int GAP_DP = 4;
    static final long MOVE_MS = 220;
    private static final String ICON = "profile_tab_icon_view";

    private final boolean night;
    private final float density;
    private final FrostedBackdrop frost =
            new FrostedBackdrop(FamilyNames.CLEAN_LOOK, "profile tabs glass", "hushgram-profile-tabs-glass");
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final RectF line = new RectF();
    private WeakReference<ViewGroup> tabs;
    private boolean shown;
    private float at = -1f;
    private float from;
    private int to = -1;
    private long movedAt;
    private int pressed = -1;

    ProfileTabsPill(Context context, ViewGroup tabs, boolean night) {
        super(context);
        this.night = night;
        this.tabs = new WeakReference<>(tabs);
        density = context.getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density * 0.9f));
        marker.setColor(night ? 0x40ffffff : 0x29787880);
        setAlpha(0f);
        setVisibility(INVISIBLE);
        // Instagram's own tabs are what a screen reader reads.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    /** How wide it is on a page [page] wide. */
    static int wide(int page, float density) {
        return Math.round(Math.min(page - 2 * SIDE_DP * density, WIDEST_DP * density));
    }

    void follow(ViewGroup tabs) {
        if (this.tabs.get() != tabs) this.tabs = new WeakReference<>(tabs);
    }

    /** Stands [top] down the page, [share] of it showing. */
    void place(float top, float share) {
        if (getTranslationY() != top) setTranslationY(top);
        shown = share > 0.5f;
        if (getAlpha() != share) setAlpha(share);
        int visible = share > 0f ? VISIBLE : INVISIBLE;
        if (getVisibility() != visible) setVisibility(visible);
        if (visible == VISIBLE && getWidth() > 0) {
            frost.record(this, SystemClock.uptimeMillis());
            invalidate();
        }
    }

    /** Instagram's tabs, each a view a tap opens it with. */
    private List<View> each() {
        List<View> each = new ArrayList<>();
        ViewGroup tabs = this.tabs.get();
        View strip = tabs == null || tabs.getChildCount() == 0 ? null : tabs.getChildAt(0);
        for (int i = 0; strip instanceof ViewGroup && i < ((ViewGroup) strip).getChildCount(); i++) {
            View tab = ((ViewGroup) strip).getChildAt(i);
            if (tab.getVisibility() == VISIBLE) each.add(tab);
        }
        return each;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        shape.set(0, 0, width, height);
        rim.setShader(new LinearGradient(0, 0, Math.min(width, height * 5f), height,
                new int[]{0xb3ffffff, 0x4dffffff, 0x33ffffff, 0x80ffffff}, new float[]{0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        float radius = shape.height() / 2f;
        boolean blurred = frost.draw(canvas, shape, radius);
        tint.setColor(night ? blurred ? 0x66000000 : 0xe61c1c1e : blurred ? 0x66ffffff : 0xe6ffffff);
        canvas.drawRoundRect(shape, radius, radius, tint);
        List<View> each = each();
        int slots = slots(each);
        if (!each.isEmpty()) {
            float wide = shape.width() / slots;
            int chosen = -1;
            for (int i = 0; i < each.size(); i++) if (each.get(i).isSelected()) chosen = i;
            if (chosen >= 0) {
                float middle = slide(chosen);
                float inset = 4 * density;
                line.set(middle * wide + inset, inset, (middle + 1) * wide - inset, shape.height() - inset);
                canvas.drawRoundRect(line, line.height() / 2f, line.height() / 2f, marker);
            }
            for (int i = 0; i < each.size(); i++) {
                View icon = ProfileCover.in(each.get(i), ICON);
                if (icon == null || icon.getWidth() <= 0) continue;
                int save = canvas.save();
                canvas.translate((i + 0.5f) * wide - icon.getWidth() / 2f, (shape.height() - icon.getHeight()) / 2f);
                icon.draw(canvas);
                canvas.restoreToCount(save);
            }
            // Past Instagram's tabs, the one HushGram draws over the row's last slot.
            ViewGroup row = tabs.get();
            for (int i = each.size(); row != null && i < slots; i++) {
                float slot = row.getWidth() / (float) slots;
                int save = canvas.save();
                canvas.translate((i + 0.5f) * wide - (i + 0.5f) * slot, (shape.height() - row.getHeight()) / 2f);
                float keep = Math.min(slot, wide) / 2f - 4 * density;
                canvas.clipRect((i + 0.5f) * slot - keep, row.getHeight() * 0.2f, (i + 0.5f) * slot + keep, row.getHeight() * 0.8f);
                row.draw(canvas);
                canvas.restoreToCount(save);
            }
        }
        float half = rim.getStrokeWidth() / 2f;
        line.set(shape);
        line.inset(half, half);
        canvas.drawRoundRect(line, radius - half, radius - half, rim);
    }

    /** Where the marker is on its way to tab [chosen]. */
    private float slide(int chosen) {
        long now = SystemClock.uptimeMillis();
        if (at < 0f) {
            at = from = chosen;
            to = chosen;
        }
        if (to != chosen) {
            from = at;
            to = chosen;
            movedAt = now;
        }
        float share = Math.min(1f, (now - movedAt) / (float) MOVE_MS);
        at = from + (to - from) * (1f - (1f - share) * (1f - share));
        if (share < 1f) postInvalidateOnAnimation();
        return at;
    }

    /** How many equal slots Instagram's row is shared out in: one for each tab, or more where HushGram adds one. */
    private int slots(List<View> each) {
        ViewGroup row = tabs.get();
        if (row == null || each.isEmpty() || each.get(0).getWidth() <= 0) return Math.max(1, each.size());
        return slots(row.getWidth(), each.get(0).getWidth(), each.size());
    }

    static int slots(int row, int tab, int count) {
        return Math.max(count, Math.min(count + 2, Math.round(row / (float) tab)));
    }

    /** A tap on slot [at] of Instagram's row itself. */
    private void tapRow(int at, int slots) {
        ViewGroup row = tabs.get();
        if (row == null) return;
        long now = SystemClock.uptimeMillis();
        float x = (at + 0.5f) * row.getWidth() / slots;
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now + (action == MotionEvent.ACTION_UP ? 40 : 0), action, x, row.getHeight() / 2f, 0);
            row.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    static int tabAt(float x, float width, int count) {
        if (count <= 0 || x < 0 || x >= width) return -1;
        return (int) (x / (width / count));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!shown) return false;
        List<View> each = each();
        int over = event.getY() < 0 || event.getY() > getHeight() ? -1 : tabAt(event.getX(), getWidth(), slots(each));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = over;
                return over >= 0;
            case MotionEvent.ACTION_UP:
                if (over >= 0 && over == pressed) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                    if (over < each.size()) each.get(over).performClick();
                    else tapRow(over, slots(each));
                }
                pressed = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                return true;
            default:
                return true;
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        frost.release();
    }
}
