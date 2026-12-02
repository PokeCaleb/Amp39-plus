package com.amp39.player.utils;

import android.content.Context;
import android.graphics.Color;
import androidx.annotation.AttrRes;
import com.google.android.material.color.MaterialColors;

/** Lee un color del tema ACTUAL (cambia con el tema elegido, a diferencia de un color fijo). */
public final class ThemeColors {

    private ThemeColors() {}

    public static int get(Context ctx, @AttrRes int attr) {
        return MaterialColors.getColor(ctx, attr, Color.MAGENTA);
    }
}
