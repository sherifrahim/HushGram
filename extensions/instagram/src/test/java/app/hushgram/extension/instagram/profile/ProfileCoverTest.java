/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.profile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ProfileCoverTest {
    @Test
    public void theTabsDockOverTheirOwnHeight() {
        assertEquals("a row away", 0f, ProfileCover.docked(312, 168, 144), 0.001f);
        assertEquals(0.5f, ProfileCover.docked(240, 168, 144), 0.001f);
        assertEquals("under the bar", 1f, ProfileCover.docked(168, 168, 144), 0.001f);
        assertEquals("scrolled away", 1f, ProfileCover.docked(-500, 168, 144), 0.001f);
        assertEquals("far down", 0f, ProfileCover.docked(1200, 168, 144), 0.001f);
    }

    @Test
    public void theCountsShrinkOnlyAsFarAsReadable() {
        assertEquals(40f, ProfileCover.fits(40, 30, 500, 600), 0.001f);
        assertEquals(32f, ProfileCover.fits(40, 30, 500, 400), 0.001f);
        assertEquals(30f, ProfileCover.fits(40, 30, 5000, 400), 0.001f);
    }

    @Test
    public void theCoverFillsItsPlaceAndKeepsItsMiddle() {
        // A square photo in a place twice as tall as wide: as tall as it, its sides cut alike.
        assertArrayEquals(new float[]{2, 0, -50, 0, 2, 0, 0, 0, 1}, ProfileCoverPhoto.fill(100, 100, new RectF(0, 0, 100, 200)), 0.001f);
    }

    @Test
    public void thePillFillsAPhoneAndStopsGrowingOnAFoldable() {
        assertEquals(1080 - 96, ProfileTabsPill.wide(1080, 3f));
        assertEquals(1155, ProfileTabsPill.wide(2208, 2.625f));
    }

    @Test
    public void anImageStillLoadingIsFlat() {
        assertTrue(ProfileCoverPhoto.flat(new int[]{0xff121417, 0xff131518, 0xff121417}));
        assertFalse(ProfileCoverPhoto.flat(new int[]{0xff121417, 0xff806040, 0xff121417}));
    }

    @Test
    public void thePillHasASlotForATabHushGramAdds() {
        assertEquals("Instagram's four alone", 4, ProfileTabsPill.slots(1080, 270, 4));
        assertEquals("and Saved", 5, ProfileTabsPill.slots(1080, 216, 4));
        assertEquals(0, ProfileTabsPill.tabAt(10, 1000, 5));
        assertEquals(4, ProfileTabsPill.tabAt(999, 1000, 5));
        assertEquals(-1, ProfileTabsPill.tabAt(1000, 1000, 5));
    }
}
