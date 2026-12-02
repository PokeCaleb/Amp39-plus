package com.amp39.player;

import android.app.Application;
import androidx.fragment.app.Fragment;
import com.amp39.player.downloads.DownloadEngine;
import com.amp39.player.ui.downloads.DownloadsFragment;

/** Variante FULL (GitHub, código abierto): incluye la descarga de música y videos. */
public final class Features {

    public static final boolean DOWNLOADS = true;

    private Features() {}

    /** Prepara yt-dlp y ffmpeg en segundo plano (la primera vez extrae archivos y tarda unos segundos). */
    public static void onAppCreate(Application app) {
        Thread t = new Thread(() -> DownloadEngine.init(app), "amp39-download-init");
        t.setDaemon(true);
        t.start();
    }

    /** Sección Descargas de la barra de navegación. */
    public static Fragment newDownloadsSection() {
        return DownloadsFragment.newInstance(false);
    }
}
