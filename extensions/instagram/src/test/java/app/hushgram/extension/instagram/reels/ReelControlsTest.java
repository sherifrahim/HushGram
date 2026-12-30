/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.reels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.RectF;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/** Where the glass behind a reel's name ends. */
@RunWith(RobolectricTestRunner.class)
public class ReelControlsTest {
    private static final int NAME = 0x7f0b0b55;
    private static final int PHOTO = 0x7f0b0b54;
    private static final int FOLLOW = 0x7f0b2119;
    private Context context;
    private FrameLayout page;
    private FrameLayout row;
    private FrameLayout author;

    @Before
    public void setUp() {
        android.app.Activity activity = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        context = activity;
        ReelControls.idForTests(context, ReelButtonRow.NAME, NAME);
        ReelControls.idForTests(context, ReelButtonRow.PHOTO, PHOTO);
        ReelControls.idForTests(context, ReelControls.FOLLOW, FOLLOW);
        page = new Fixed(context);
        row = new Fixed(context);
        author = new Fixed(context);
        activity.setContentView(page);
        page.addView(row);
        row.addView(author);
    }

    /** Leaves each child where a test put it, as Litho's hosts do. */
    private static final class Fixed extends FrameLayout {
        Fixed(Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) { }
    }

    private View put(FrameLayout in, int id, int left, int right) {
        View view = new View(context);
        view.setId(id);
        in.addView(view);
        view.layout(left, 30, right, 80);
        return view;
    }

    private RectF box() {
        page.layout(0, 0, 1080, 2077);
        row.layout(42, 1795, 943, 1936);
        return ReelControls.nameBox(new ReelControls.Reel(page, null, author));
    }

    @Test
    public void theGlassEndsWithWhatTheRowShowsNotWithTheRow() {
        put(author, PHOTO, 10, 105);
        put(author, NAME, 115, 354);
        put(author, View.NO_ID, 115, 538);
        author.layout(0, 0, 901, 141);
        assertEquals("the song under the name", 538f, box().right, 0f);
        View follow = put(author, FOLLOW, 560, 740);
        assertEquals("Follow", 740f, box().right, 0f);
        follow.setVisibility(View.GONE);
        assertEquals("Follow hidden", 538f, box().right, 0f);
    }

    @Test
    public void aRowAsNarrowAsItsWordsKeepsItsGlass() {
        put(author, PHOTO, 10, 105);
        put(author, NAME, 115, 354);
        author.layout(0, 0, 354, 141);
        put(row, FOLLOW, 370, 547);
        assertEquals(547f, box().right, 0f);
    }

    @Test
    public void aNameStretchedAcrossTheRowEndsWithItsLastLetter() {
        put(author, PHOTO, 10, 105);
        TextView name = new TextView(context);
        name.setId(NAME);
        name.setText("sam");
        author.addView(name);
        name.measure(View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY));
        name.layout(115, 30, 895, 78);
        author.layout(0, 0, 901, 141);
        assertTrue(String.valueOf(box().right), box().right < 400f);
    }
}
