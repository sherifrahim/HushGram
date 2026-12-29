/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import android.content.Context;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import app.hushgram.extension.shared.ResourceIdCache;
import app.hushgram.extension.shared.Utils;

/** Finds a reel's button column and its author's row, and where the shown parts of each are, for Clean look. */
public final class ReelControls {
    /** One reel on screen. */
    public static final class Reel {
        public final ViewGroup page;
        @Nullable public final View column;
        @Nullable public final View author;
        /** What holds the author and, beside it, Follow: the author's own parent. */
        @Nullable public final View nameRow;

        Reel(ViewGroup page, @Nullable View column, @Nullable View author) {
            this.page = page;
            this.column = column;
            this.author = author;
            nameRow = author != null && author.getParent() instanceof ViewGroup && author.getParent() != page
                    ? (View) author.getParent() : author;
        }
    }

    private static final ResourceIdCache ids = new ResourceIdCache();

    private ReelControls() {
    }

    /** Gives [name] an id of its own, for tests. */
    static void idForTests(Context context, String name, int id) {
        ids.putForTests(Utils.resourcePackage(context), name, id);
    }

    static int id(Context context, String name) {
        return ids.resolve(context.getResources(), Utils.resourcePackage(context), name, false);
    }

    /** The reels laid out in every shown Reels viewer under [root]. */
    public static List<Reel> shown(View root) {
        List<Reel> found = new ArrayList<>();
        Context context = root.getContext();
        int pagerId = id(context, ReelButtonRow.PAGER);
        int columnId = id(context, ReelButtonRow.COLUMN);
        int authorId = id(context, ReelButtonRow.AUTHOR);
        if (pagerId == 0 || columnId == 0) return found;
        List<View> pagers = new ArrayList<>();
        ReelButtonRow.shownWithId(root, pagerId, pagers);
        for (View pager : pagers) {
            if (!(pager instanceof ViewGroup)) continue;
            ViewGroup pages = ReelButtonRow.pagesOf((ViewGroup) pager);
            for (int i = 0; i < pages.getChildCount(); i++) {
                View page = pages.getChildAt(i);
                if (!(page instanceof ViewGroup)) continue;
                View column = page.findViewById(columnId);
                View author = authorId == 0 ? null : page.findViewById(authorId);
                if (column != null || author != null) found.add(new Reel((ViewGroup) page, column, author));
            }
        }
        return found;
    }

    /** Where the buttons [column] shows are, together, in its own coordinates, or null when it shows none. */
    @Nullable
    public static RectF buttonsBox(View column) {
        List<View> buttons = new ArrayList<>();
        ReelButtonRow.buttonsIn(column, buttons, 0);
        return around(buttons, column);
    }

    /** Instagram's own id on the Follow button beside a reel's author. */
    static final String FOLLOW = "inline_follow_button";

    /** Where the picture, the name, the line under it and Follow are in {@link Reel#nameRow}, or null without a name. */
    @Nullable
    public static RectF nameBox(Reel reel) {
        View row = reel.nameRow;
        View author = reel.author;
        if (row == null || author == null) return null;
        Context context = row.getContext();
        View name = author.findViewById(id(context, ReelButtonRow.NAME));
        View photo = author.findViewById(id(context, ReelButtonRow.PHOTO));
        if (name == null || !name.isShown() || name.getWidth() <= 0) return null;
        List<View> parts = new ArrayList<>();
        parts.add(name);
        if (photo != null && photo.isShown() && photo.getWidth() > 0) parts.add(photo);
        RectF box = around(parts, row);
        float[] at = placeIn(author, row);
        if (box == null || at == null) return null;
        // The author's row is as wide as the name or the line under it, whichever is longer.
        box.right = Math.max(box.right, at[0] + author.getWidth());
        int followId = id(context, FOLLOW);
        View follow = followId == 0 ? null : row.findViewById(followId);
        if (follow != null && follow.isShown() && follow.getWidth() > 0) {
            RectF button = around(java.util.Collections.singletonList(follow), row);
            if (button != null) box.right = Math.max(box.right, button.right);
        }
        return box;
    }

    @Nullable
    private static RectF around(List<View> views, View in) {
        RectF box = null;
        for (View view : views) {
            float[] at = placeIn(view, in);
            if (at == null) continue;
            RectF one = new RectF(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
            if (box == null) box = one;
            else box.union(one);
        }
        return box;
    }

    /** {@link ReelButtonRow#placeIn}. */
    @Nullable
    public static float[] placeIn(View view, View page) {
        return ReelButtonRow.placeIn(view, page);
    }
}
