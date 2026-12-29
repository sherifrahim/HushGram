/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.res.Configuration;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ScreenShapeTest {
    private static Configuration screen(int wide, int tall) {
        Configuration made = new Configuration();
        made.screenWidthDp = wide;
        made.screenHeightDp = tall;
        made.densityDpi = 420;
        made.fontScale = 1f;
        made.uiMode = Configuration.UI_MODE_NIGHT_YES;
        return made;
    }

    @Test
    public void unfoldingTurningAndTheThemeMakeAnotherScreen() {
        int folded = ScreenShape.of(screen(384, 832));
        assertEquals(folded, ScreenShape.of(screen(384, 832)));
        assertNotEquals("unfolded", folded, ScreenShape.of(screen(768, 832)));
        assertNotEquals("turned", folded, ScreenShape.of(screen(832, 384)));
        Configuration day = screen(384, 832);
        day.uiMode = Configuration.UI_MODE_NIGHT_NO;
        assertNotEquals("by day", folded, ScreenShape.of(day));
    }

    @Test
    public void theKeyboardComingOutIsTheSameScreen() {
        Configuration typing = screen(384, 832);
        typing.keyboardHidden = Configuration.KEYBOARDHIDDEN_NO;
        assertEquals(ScreenShape.of(screen(384, 832)), ScreenShape.of(typing));
    }
}
