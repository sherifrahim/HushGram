/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.StyleSpan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
public class PhotoPostsTest {
    private static Layout caption(String text, int styled) {
        SpannableString words = new SpannableString(text);
        if (styled > 0) words.setSpan(new StyleSpan(Typeface.BOLD), 0, styled, 0);
        return StaticLayout.Builder.obtain(words, 0, words.length(), new TextPaint(), 1000).build();
    }

    @Test
    public void aCaptionLosesTheNameItStartsWith() {
        Layout made = PhotoPosts.withoutName(caption("maya_1.2 Finally met the sea.", 8));
        assertNotNull(made);
        assertEquals("Finally met the sea.", made.getText().toString());
    }

    @Test
    public void aCaptionThatOnlyStartsWithAWordKeepsIt() {
        assertNull(PhotoPosts.withoutName(caption("finally met the sea", 0)));
        assertNull("bold past the word", PhotoPosts.withoutName(caption("finally met the sea", 15)));
        assertNull("nothing but the name", PhotoPosts.withoutName(caption("maya ", 4)));
        assertEquals(0, PhotoPosts.nameEnd("Finally met"));
        assertEquals(0, PhotoPosts.nameEnd("maya"));
    }

    @SuppressWarnings("unused")
    private static class Tree {
        static final Object LOCK = new Object();
        static StringBuilder empty;
        static Shape emptyShape;
        int width;
        Shape root;
    }

    private static class Shape { }

    @Test
    public void theRootIsTheFieldTypedLikeTheEmptyOne() {
        assertEquals("root", PhotoPosts.rootField(Tree.class).getName());
        assertNull(PhotoPosts.rootField(Shape.class));
    }

    /** How much of [color] shows, once a dot's colors are swapped by [matrix]. */
    private static float shows(float[] matrix, int color) {
        float alpha = matrix[15] * android.graphics.Color.red(color) + matrix[16] * android.graphics.Color.green(color)
                + matrix[17] * android.graphics.Color.blue(color) + matrix[18] * android.graphics.Color.alpha(color) + matrix[19];
        return Math.max(0f, Math.min(255f, alpha));
    }

    @Test
    public void theChosenDotStandsOutAndTheRoomRoundItStaysClear() {
        int chosen = 0xff4a5df9;
        assertTrue(shows(PhotoPosts.DOTS_DARK, chosen) > 230);
        assertTrue(shows(PhotoPosts.DOTS_DARK, 0xff555555) < 140);
        assertEquals(0f, shows(PhotoPosts.DOTS_DARK, 0), 0f);
        assertTrue(shows(PhotoPosts.DOTS_LIGHT, chosen) > 200);
        assertTrue(shows(PhotoPosts.DOTS_LIGHT, 0xffdbdbdb) < 140);
        assertEquals(0f, shows(PhotoPosts.DOTS_LIGHT, 0), 0f);
    }

    @Test
    public void byDayWordsTurnWhiteAndKeepTheirHue() {
        assertEquals(0xffffffff, PhotoPosts.Turned.turn(0xff000000));
        assertEquals(0xff000000, PhotoPosts.Turned.turn(0xffffffff));
        int link = PhotoPosts.Turned.turn(0xff1e3a8a);
        assertTrue("a dark blue link is a light blue one", (link & 255) > (link >> 16 & 255) && (link >> 16 & 255) > 120);
    }

    @Test
    public void aVideoLeftAsWideAsTheFoldedScreenCoversItsPost() {
        assertEquals(1840 / 1080f, PhotoPosts.covers(1840, 1740, 1080, 1920), 0.001f);
        assertEquals("cropped as Instagram does", 1f, PhotoPosts.covers(1840, 1740, 1840, 3272), 0f);
        assertEquals("rounding", 1f, PhotoPosts.covers(1080, 1351, 1080, 1350), 0f);
        assertEquals("not laid out yet", 1f, PhotoPosts.covers(1840, 1740, 0, 0), 0f);
    }

    @Test
    public void aRowThatSaysItIsEmptyGetsTheHeightOfItsButtons() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        row.setLayoutParams(new android.view.ViewGroup.MarginLayoutParams(-1, -2));
        android.view.View buttons = new android.view.View(context);
        assertEquals("nothing in it", false, PhotoPosts.hold(row));
        row.addView(buttons);
        assertEquals("nothing laid out in it", false, PhotoPosts.hold(row));
        buttons.layout(0, 0, 1080, 253);
        assertTrue(PhotoPosts.hold(row));
        assertEquals(253, row.getLayoutParams().height);
        assertEquals("once is enough", false, PhotoPosts.hold(row));
        row.layout(0, 0, 1080, 253);
        buttons.layout(0, 0, 1080, 400);
        assertTrue("a caption opened up", PhotoPosts.hold(row));
        assertEquals(400, row.getLayoutParams().height);
        PhotoPosts.letGo(row);
        assertEquals("another post's now", -2, row.getLayoutParams().height);
    }

    @Test
    public void aRowWithASizeOfItsOwnIsLeftAlone() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout row = new android.widget.FrameLayout(context);
        row.setLayoutParams(new android.view.ViewGroup.MarginLayoutParams(-1, -2));
        android.view.View buttons = new android.view.View(context);
        row.addView(buttons);
        row.layout(0, 0, 1080, 253);
        buttons.layout(0, 0, 1080, 173);
        assertEquals(false, PhotoPosts.hold(row));
        assertEquals(-2, row.getLayoutParams().height);
    }

    @Test
    public void aCaptionKeepsToItsPost() {
        assertEquals("as wide as it was", 1000, PhotoPosts.fits(1000, 1000));
        assertEquals("room to spare", 1000, PhotoPosts.fits(1000, 1200));
        assertEquals("laid out past the post", 700, PhotoPosts.fits(1000, 700));
        assertEquals("not laid out yet", 1000, PhotoPosts.fits(1000, 0));
        Layout made = PhotoPosts.withoutName(caption("maya_1.2 Finally met the sea.", 8), false, 700);
        assertEquals(700, made.getWidth());
        assertEquals("Finally met the sea.", made.getText().toString());
        assertEquals(500, PhotoPosts.again(made, made.getText(), 500).getWidth());
    }

    @Test
    public void aTabletsPostIsNarrowEnoughToSeeWhole() {
        assertEquals("a phone's post is as wide as its screen", 0, PhotoPosts.side(1080, 411, 923, 2.625f));
        assertEquals("a phone on its side", 0, PhotoPosts.side(2424, 923, 411, 2.625f));
        assertEquals("a tablet held upright", 160, PhotoPosts.side(1600, 800, 1280, 2f));
        int side = PhotoPosts.side(2560, 1280, 800, 2f);
        assertEquals("a tablet on its side", 800, side);
        assertTrue("its tallest post fits", (2560 - 2 * side) * 4 / 3f <= 800 * 2f * 0.8f + 1);
        assertEquals("not laid out yet", 0, PhotoPosts.side(0, 800, 1280, 2f));
    }

    @Test
    public void theMenuIsFoundWhereItStandsWhateverHoldsIt() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.FrameLayout header = new android.widget.FrameLayout(context);
        android.widget.FrameLayout holder = new android.widget.FrameLayout(context);
        android.view.View menu = new android.view.View(context);
        header.addView(holder);
        holder.addView(menu);
        header.layout(0, 0, 1080, 137);
        holder.layout(965, 0, 1080, 137);
        menu.layout(0, 5, 115, 132);
        assertEquals(965f, PhotoPosts.leftIn(menu, header), 0f);
        assertEquals("on its own", 965f, PhotoPosts.leftIn(holder, header), 0f);
    }

    @Test
    public void theGlowBlursWithoutChangingAPlainPhoto() {
        int[] plain = new int[PhotoGlow.WIDE * PhotoGlow.TALL];
        Arrays.fill(plain, 0xff336699);
        int[] blurred = plain.clone();
        PhotoGlow.blur(blurred, PhotoGlow.WIDE, PhotoGlow.TALL, 3);
        assertEquals(0, PhotoGlow.difference(plain, blurred));
        int[] dot = plain.clone();
        dot[PhotoGlow.WIDE * 10 + 10] = 0xffffffff;
        assertTrue("a dot is no other photo", PhotoGlow.difference(plain, dot) < PhotoGlow.SAME);
        PhotoGlow.blur(dot, PhotoGlow.WIDE, PhotoGlow.TALL, 3);
        assertTrue("spread", dot[PhotoGlow.WIDE * 10 + 12] != 0xff336699);
    }
}
