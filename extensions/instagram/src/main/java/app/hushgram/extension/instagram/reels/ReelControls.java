/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
        // The author's row can be as wide as the reel, so what it shows says where it ends.
        float end = end(author, author, 0f, 0);
        box.right = at[0] + (end > 0f ? Math.min(end, author.getWidth()) : author.getWidth());
        int followId = id(context, FOLLOW);
        View follow = followId == 0 ? null : row.findViewById(followId);
        if (follow != null && follow.isShown() && follow.getWidth() > 0) {
            RectF button = around(java.util.Collections.singletonList(follow), row);
            if (button != null) box.right = Math.max(box.right, button.right);
        }
        return box;
    }

    /** Where what [view] shows ends in [author], whose own coordinates [view] starts [left] along, or 0 for nothing. */
    static float end(View view, View author, float left, int depth) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0 || depth > 12) return 0f;
        List<Drawable> drawn = drawn(view);
        float end = 0f;
        for (Drawable one : drawn == null ? new ArrayList<Drawable>() : drawn) {
            Layout words = wordsOf(one);
            if (words != null) end = Math.max(end, left + one.getBounds().left + wide(words));
            else if (one.getBounds().width() < author.getWidth()) end = Math.max(end, left + one.getBounds().right);
        }
        if (view instanceof ViewGroup && ((ViewGroup) view).getChildCount() > 0) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                end = Math.max(end, end(child, author, left + child.getLeft(), depth + 1));
            }
            return end;
        }
        if (drawn != null) return end;
        // A button's own outline ends past its word.
        if (view instanceof TextView && view.getBackground() == null && ((TextView) view).getLayout() != null) {
            return left + ((TextView) view).getCompoundPaddingLeft() + wide(((TextView) view).getLayout());
        }
        return view.getWidth() < author.getWidth() ? left + view.getWidth() : 0f;
    }

    /** How far along the longest line of [words] ends. */
    static float wide(Layout words) {
        float wide = 0f;
        for (int i = 0; i < words.getLineCount(); i++) wide = Math.max(wide, words.getLineRight(i));
        return wide;
    }

    private static final Map<Class<?>, Object> drawnBy = new HashMap<>();
    private static final Map<Class<?>, Object> wordsIn = new HashMap<>();
    private static final Object NONE = new Object();

    /** What Litho draws straight on [view], one of its hosts, or null for any other view. */
    @Nullable
    @SuppressWarnings("unchecked")
    private static List<Drawable> drawn(View view) {
        Object method = drawnBy.get(view.getClass());
        if (method == null) {
            method = NONE;
            try {
                if (view.getClass().getName().startsWith("com.facebook.litho.")) method = view.getClass().getMethod("getDrawables");
            } catch (NoSuchMethodException none) {
                // Measured as any other view.
            }
            drawnBy.put(view.getClass(), method);
        }
        if (method == NONE) return null;
        try {
            return (List<Drawable>) ((Method) method).invoke(view);
        } catch (ReflectiveOperationException closed) {
            return null;
        }
    }

    /** The words [drawable] draws, or null when it isn't a text. */
    @Nullable
    private static Layout wordsOf(Drawable drawable) {
        Object field = wordsIn.get(drawable.getClass());
        if (field == null) {
            field = NONE;
            for (Field own : drawable.getClass().getDeclaredFields()) {
                if (own.getType() != Layout.class) continue;
                own.setAccessible(true);
                field = own;
                break;
            }
            wordsIn.put(drawable.getClass(), field);
        }
        if (field == NONE) return null;
        try {
            return (Layout) ((Field) field).get(drawable);
        } catch (IllegalAccessException closed) {
            return null;
        }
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
