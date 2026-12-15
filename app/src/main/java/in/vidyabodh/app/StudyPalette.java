package in.vidyabodh.app;

import android.content.res.Configuration;

final class StudyPalette {
    static final int BRAND_INK = 0xFF30251D;
    static final int BRAND_GOLD = 0xFFFFD45B;
    final boolean dark;
    final int background, gold, orange, tint, text, secondary, accent, outline, surface, success, successSurface;

    StudyPalette(boolean dark) {
        this.dark = dark;
        background = dark ? 0xFF201913 : 0xFFFFF9EC;
        gold = BRAND_GOLD;
        orange = dark ? 0xFFFFA65F : 0xFFE86A24;
        tint = dark ? 0xFF473026 : 0xFFFCE4D2;
        text = dark ? 0xFFFFECD8 : BRAND_INK;
        secondary = dark ? 0xFFD2B9A4 : 0xFF6F5B4C;
        accent = dark ? 0xFFFFB486 : 0xFF9A3812;
        outline = dark ? 0xFF584335 : 0xFFEDDECB;
        surface = dark ? 0xFF2C221B : 0xFFFFFDFA;
        success = dark ? 0xFFABE1C5 : 0xFF245942;
        successSurface = dark ? 0xFF263D33 : 0xFFE2F2E8;
    }

    static boolean isDark(String choice, Configuration configuration) {
        return "dark".equals(choice) || ("system".equals(choice)
                && (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
    }
}
