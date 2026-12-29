/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.hushgram.extension.instagram.settings.FamilyNames;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.instagram.settings.SettingsStatus;
import app.hushgram.extension.shared.Utils;
import app.hushgram.extension.shared.ViewWatcher;
import app.hushgram.extension.shared.diagnostics.HookStatus;
import app.hushgram.extension.shared.settings.HushgramPause;

/**
 * Big Reels title (Clean look): the titles on the Reels tab's top bar, drawn {@link #SCALE} times their size from
 * the screen's left edge, with the Create button that stood there out of the way. Only drawn larger and moved, so
 * Instagram's own layout of the bar stays, and a bar without titles (a reel opened from a post) is left alone.
 */
public final class ReelsBigTitle {
    static final String BAR = "clips_viewer_action_bar";
    static final String START = "clips_action_bar_start_action_buttons";
    static final String END = "clips_action_bar_end_action_buttons";
    static final String TITLES = "action_bar_tab_layout";
    /** What holds the titles. It's what is drawn larger, since it cuts off what goes past its edges. */
    static final String HOLDER = "clips_viewer_action_bar_title_container";
    static final float SCALE = 1.3f;
    /** The room at the screen's edge, as wide as the one before a reel's name. */
    static final int EDGE_DP = 16;

    private static final Map<Activity, Member> members = new WeakHashMap<>();
    private static final Map<View, Boolean> enlarged = new WeakHashMap<>();
    private static final Map<View, Integer> hidden = new WeakHashMap<>();
    private static boolean registered;

    private ReelsBigTitle() {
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
            });
        } catch (Throwable failure) {
            HookStatus.threw(FamilyNames.CLEAN_LOOK, "reels title start", failure);
        }
    }

    static boolean wanted() {
        return Utils.settingsReady() && !HushgramPause.isPaused() && Settings.CLEAN_REELS_TITLE.get();
    }

    private static final class Member implements ViewWatcher.Member {
        @Override public boolean wanted() {
            return true;
        }

        @Override public boolean preDraw(Activity owner, boolean laidOut) {
            try {
                if (!ReelsBigTitle.wanted()) putBack();
                else if (laidOut) look(owner.getWindow().getDecorView());
            } catch (Throwable failure) {
                HookStatus.threw(FamilyNames.CLEAN_LOOK, "reels title", failure);
            }
            return false;
        }
    }

    static void look(View root) {
        Context context = root.getContext();
        int barId = ReelControls.id(context, BAR);
        if (barId == 0) return;
        List<View> bars = new ArrayList<>();
        ReelButtonRow.shownWithId(root, barId, bars);
        for (View bar : bars) enlarge(bar, context);
    }

    private static void enlarge(View bar, Context context) {
        View titles = bar.findViewById(ReelControls.id(context, TITLES));
        View holder = bar.findViewById(ReelControls.id(context, HOLDER));
        if (titles == null || holder == null || !titles.isShown() || titles.getWidth() <= 0) return;
        float density = bar.getResources().getDisplayMetrics().density;
        float inX = left(titles, holder);
        float inY = top(titles, holder) + titles.getHeight() / 2f;
        View end = bar.findViewById(ReelControls.id(context, END));
        float edge = EDGE_DP * density;
        float room = (end == null || !end.isShown() || end.getWidth() == 0 ? bar.getWidth() : left(end, bar)) - edge;
        float scale = Math.max(1f, Math.min(SCALE, room / titles.getWidth()));
        float move = edge - left(holder, bar) - inX * scale;
        holder.setPivotX(0f);
        holder.setPivotY(inY);
        if (holder.getScaleX() != scale) {
            holder.setScaleX(scale);
            holder.setScaleY(scale);
        }
        if (holder.getTranslationX() != move) holder.setTranslationX(move);
        if (enlarged.put(holder, Boolean.TRUE) == null) HookStatus.counted(FamilyNames.CLEAN_LOOK, "Reels titles made larger");
        View start = bar.findViewById(ReelControls.id(context, START));
        if (start != null && start.getVisibility() == View.VISIBLE) {
            hidden.put(start, View.VISIBLE);
            start.setVisibility(View.INVISIBLE);
        }
    }

    /** Where [view] was laid out in [within], whatever moved it since. */
    private static float left(View view, View within) {
        float at = 0f;
        for (View step = view; step != within && step != null;
                step = step.getParent() instanceof View ? (View) step.getParent() : null) at += step.getLeft();
        return at;
    }

    private static float top(View view, View within) {
        float at = 0f;
        for (View step = view; step != within && step != null;
                step = step.getParent() instanceof View ? (View) step.getParent() : null) at += step.getTop();
        return at;
    }

    private static void putBack() {
        if (enlarged.isEmpty() && hidden.isEmpty()) return;
        for (View titles : new ArrayList<>(enlarged.keySet())) {
            if (titles == null) continue;
            titles.setScaleX(1f);
            titles.setScaleY(1f);
            titles.setTranslationX(0f);
        }
        enlarged.clear();
        for (View start : new ArrayList<>(hidden.keySet())) {
            if (start != null && start.getVisibility() == View.INVISIBLE) start.setVisibility(View.VISIBLE);
        }
        hidden.clear();
    }
}
