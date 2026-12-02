package com.amp39.player;

import android.app.Application;
import androidx.fragment.app.Fragment;

/**
 * Funciones que cambian según la variante. Esta es la variante PLAY (Google Play): reproductor de
 * canciones ya descargadas, sin ninguna función de descarga.
 */
public final class Features {

    /** Constante de compilación: el código bajo "if (Features.DOWNLOADS)" se elimina del release. */
    public static final boolean DOWNLOADS = false;

    private Features() {}

    public static void onAppCreate(Application app) {}

    /** Esta variante no tiene la sección Descargas. */
    public static Fragment newDownloadsSection() { return null; }
}
