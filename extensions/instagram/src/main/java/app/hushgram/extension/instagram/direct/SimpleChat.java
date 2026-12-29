/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.direct;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.hushgram.extension.instagram.feed.PhotoPosts;
import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.instagram.settings.SettingsStatus;
import app.hushgram.extension.shared.ResourceIdCache;
import app.hushgram.extension.shared.Utils;
import app.hushgram.extension.shared.ViewWatcher;
import app.hushgram.extension.shared.diagnostics.HookStatus;
import app.hushgram.extension.shared.settings.HushgramPause;

/**
 * Simpler chats (Clean look): at the top of a chat its picture stands over the name, both in the middle, and the
 * message box is an outline with a plain camera button. Glass in chats ({@link GlassChat}) keeps its own box.
 *
 * <p>Views are only moved and scaled, so a tap on the picture or the name does what it did. Where the call buttons
 * leave no room in the middle of the bar, both stand as near it as they can.
 */
public final class SimpleChat {
    static final String HEADER = "direct_thread_header";
    static final String PICTURE = "header_avatar";
    static final String NAMES = "header_title_subtitle_container";
    static final String BACK = "header_left_button";
    static final String BUTTONS = "header_right_buttons";
    static final String BOX = "row_thread_composer_textarea_container";
    static final String CAMERA = "row_thread_composer_button_camera";

    private static final ResourceIdCache ids = new ResourceIdCache();
    private static final Map<Activity, Member> members = new WeakHashMap<>();
    private static final Map<Object, Runnable> undo = new LinkedHashMap<>();
    private static boolean registered;

    private SimpleChat() {
    }

    /** Called as the application starts. Does nothing in a build without Clean look. */
    public static void install(Context context) {
        try {
            if (registered || !(context instanceof Application) || !SettingsStatus.cleanLook()) return;
            registered = true;
            ViewWatcher.onResumeAndPause((Application) context, activity -> {
                Member member = members.computeIfAbsent(activity, made -> new Member());
                if (!ViewWatcher.joined(activity, member)) ViewWatcher.join(activity, member);
            }, activity -> {
                Member member = members.remove(activity);
                if (member != null) ViewWatcher.leave(activity, member);
                putBack();
            });
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "simple chat start", failure);
        }
    }

    static boolean on() {
        return SettingsStatus.cleanLook() && Utils.settingsReady() && !HushgramPause.isPaused() && Settings.CLEAN_CHATS.get();
    }

    private static final class Member implements ViewWatcher.Member {
        private boolean broken;

        @Override public boolean wanted() {
            return true;
        }

        @Override public boolean preDraw(Activity owner, boolean laidOut) {
            if (broken) return false;
            try {
                if (!on()) {
                    putBack();
                    return false;
                }
                if (!laidOut) return false;
                View header = in(owner.getWindow().getDecorView(), HEADER);
                if (header instanceof ViewGroup && header.isShown()) top((ViewGroup) header);
                View box = in(owner.getWindow().getDecorView(), BOX);
                if (box != null && box.isShown() && !Settings.GLASS_CHAT.get()) box(box);
            } catch (Throwable failure) {
                broken = true;
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "simple chat", failure);
                putBack();
            }
            return false;
        }
    }

    @Nullable private static View in(View view, String name) {
        Context context = view.getContext();
        int id = ids.resolve(context.getResources(), Utils.resourcePackage(context), name, false);
        return id == 0 ? null : view.findViewById(id);
    }

    /** The middle line of the bar, [half] of what stands on it to each side, kept off what's at its ends. */
    static float axis(float wide, float start, float end, float half) {
        float middle = wide / 2f;
        if (end - start <= 2 * half) return (start + end) / 2f;
        return Math.max(start + half, Math.min(end - half, middle));
    }

    private static void top(ViewGroup header) {
        View picture = in(header, PICTURE);
        View names = in(header, NAMES);
        if (picture == null || !(names instanceof ViewGroup) || picture.getParent() != header || names.getParent() != header
                || picture.getHeight() <= 0 || picture.getVisibility() != View.VISIBLE || header.getHeight() <= 0) return;
        ViewGroup lines = (ViewGroup) names;
        List<View> shown = new ArrayList<>();
        for (int i = 0; i < lines.getChildCount(); i++) {
            View line = lines.getChildAt(i);
            if (line.getVisibility() == View.VISIBLE && line.getHeight() > 0 && line.getWidth() > 0) shown.add(line);
        }
        if (shown.isEmpty() || shown.size() > 2) return;
        boolean two = shown.size() == 2;
        float tall = header.getHeight();
        View back = in(header, BACK);
        View buttons = in(header, BUTTONS);
        float start = back == null ? 0f : back.getRight();
        float end = buttons == null || buttons.getWidth() <= 0 ? header.getWidth() : buttons.getLeft();
        float[] span = new float[2];
        float half = picture.getWidth() / 2f;
        float[] middles = new float[shown.size()];
        float[] scales = new float[shown.size()];
        for (int i = 0; i < middles.length; i++) {
            CenterChatName.span(shown.get(i), span);
            middles[i] = (span[0] + span[1]) / 2f;
            // As tall on the bar as the design has them, whatever size Instagram's text is.
            scales[i] = Math.min(1f, (two ? i == 0 ? 0.235f : 0.2f : 0.27f) * tall / shown.get(i).getHeight());
            half = Math.max(half, (span[1] - span[0]) * scales[i] / 2f);
        }
        float axis = axis(header.getWidth(), start, end, half);
        boolean children = header.getClipChildren();
        boolean inside = lines.getClipChildren();
        if (undo.putIfAbsent(header, () -> {
            header.setClipChildren(children);
            lines.setClipChildren(inside);
        }) == null) HookStatus.counted(FamilyNames.CLEAN_LOOK, "chat tops centered");
        header.setClipChildren(false);
        lines.setClipChildren(false);
        put(picture, axis - (picture.getLeft() + picture.getWidth() / 2f),
                tall * (two ? 0.27f : 0.36f) - (picture.getTop() + picture.getHeight() / 2f),
                tall * (two ? 0.5f : 0.6f) / picture.getHeight());
        for (int i = 0; i < middles.length; i++) {
            View line = shown.get(i);
            float at = two ? i == 0 ? 0.64f : 0.85f : 0.8f;
            line.setPivotX(middles[i] - line.getLeft());
            put(line, axis - (lines.getLeft() + middles[i]),
                    tall * at - (lines.getTop() + line.getTop() + line.getHeight() / 2f), scales[i]);
        }
    }

    private static void put(View view, float x, float y, float scale) {
        undo.putIfAbsent(view, () -> {
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.resetPivot();
        });
        if (view.getTranslationX() != x) view.setTranslationX(x);
        if (view.getTranslationY() != y) view.setTranslationY(y);
        if (view.getScaleX() != scale) {
            view.setScaleX(scale);
            view.setScaleY(scale);
        }
    }

    /** The box's fill gives way to an outline, and the camera's blue to a plain disc. */
    private static void box(View box) {
        // The fill is the box's own, or that of the row right round it.
        View filled = box.getBackground() != null || !(box.getParent() instanceof View) ? box : (View) box.getParent();
        if (filled.getBackground() != null) shape(filled, false);
        View camera = in(box, CAMERA);
        if (camera != null && camera.getBackground() != null) shape(camera, true);
    }

    private static final class Outline extends GradientDrawable { }

    private static void shape(View view, boolean disc) {
        Drawable own = view.getBackground();
        if (own instanceof Outline) return;
        boolean night = PhotoPosts.night(view);
        float density = view.getResources().getDisplayMetrics().density;
        Outline outline = new Outline();
        outline.setCornerRadius(100 * density);
        outline.setColor(disc ? night ? 0x33ffffff : 0x66787880 : night ? 0x14ffffff : 0x0a000000);
        if (!disc) outline.setStroke(Math.max(1, Math.round(density)), night ? 0x40ffffff : 0x29000000);
        android.graphics.Rect padding = new android.graphics.Rect(view.getPaddingLeft(), view.getPaddingTop(),
                view.getPaddingRight(), view.getPaddingBottom());
        view.setBackground(outline);
        view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
        undo.put(view, () -> {
            view.setBackground(own);
            view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
        });
    }

    private static void putBack() {
        if (undo.isEmpty()) return;
        for (Runnable each : new ArrayList<>(undo.values())) each.run();
        undo.clear();
    }
}
