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
