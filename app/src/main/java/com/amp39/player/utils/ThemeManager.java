package com.amp39.player.utils;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import com.google.android.material.color.DynamicColors;
import com.amp39.player.R;
import java.util.ArrayList;
import java.util.List;

/**
 * Tema de color elegido por el usuario. Todas las pantallas leen sus colores del tema
 * (atributos), así que cambiar el tema recolorea la app completa.
 */
public final class ThemeManager {

    public static final String TEAL = "teal";
    public static final String AMOLED = "amoled";
    public static final String ROSE = "rose";
    public static final String VIOLET = "violet";
    public static final String BLUE = "blue";
    public static final String DYNAMIC = "dynamic";

    private static final String PREFS = "theme_prefs";
    private static final String KEY = "theme_key";

    private ThemeManager() {}

    public static String getKey(Context ctx) {
        String k = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, TEAL);
        if (DYNAMIC.equals(k) && !isDynamicSupported()) return TEAL;
        return k != null ? k : TEAL;
    }

    public static void setKey(Context ctx, String key) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, key).apply();
    }

    /** Colores del sistema (Material You): Android 12 (API 31) o superior. */
    public static boolean isDynamicSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /** Claves disponibles, en el orden en que se muestran. */
    public static List<String> availableKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(TEAL);
        keys.add(AMOLED);
        keys.add(ROSE);
        keys.add(VIOLET);
        keys.add(BLUE);
        if (isDynamicSupported()) keys.add(DYNAMIC);
        return keys;
    }

    public static int labelRes(String key) {
        switch (key) {
            case AMOLED:  return R.string.theme_amoled;
            case ROSE:    return R.string.theme_rose;
            case VIOLET:  return R.string.theme_violet;
            case BLUE:    return R.string.theme_blue;
            case DYNAMIC: return R.string.theme_dynamic;
            default:      return R.string.theme_teal;
        }
    }

    private static int styleRes(String key) {
        switch (key) {
            case AMOLED: return R.style.Theme_Amp39_Amoled;
            case ROSE:   return R.style.Theme_Amp39_Rose;
            case VIOLET: return R.style.Theme_Amp39_Violet;
            case BLUE:   return R.style.Theme_Amp39_Blue;
            default:     return R.style.Theme_Amp39;
        }
    }

    /** Se llama en onCreate de cada pantalla, ANTES de super.onCreate(). */
    public static void apply(Activity activity) {
        String key = getKey(activity);
        activity.setTheme(styleRes(key));
        if (DYNAMIC.equals(key) && isDynamicSupported()) {
            DynamicColors.applyToActivityIfAvailable(activity);
        }
    }
}
