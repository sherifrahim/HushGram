/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 */
package app.hushgram.extension.instagram.misc;

import android.content.res.Configuration;
import android.view.View;

/**
 * The size and look of the screen a view is on, as one number. Instagram keeps its screens as a foldable opens or
 * closes, the phone turns, or a window is resized, so what Clean look worked out for the old size has to go first.
 */
public final class ScreenShape {
    private ScreenShape() {
    }

    public static int of(View view) {
        return of(view.getResources().getConfiguration());
    }

    static int of(Configuration now) {
        int shape = now.screenWidthDp;
        shape = 31 * shape + now.screenHeightDp;
        shape = 31 * shape + now.densityDpi;
        shape = 31 * shape + Float.floatToIntBits(now.fontScale);
        return 31 * shape + (now.uiMode & Configuration.UI_MODE_NIGHT_MASK);
    }
}
