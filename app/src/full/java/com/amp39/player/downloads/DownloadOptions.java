package com.amp39.player.downloads;

/** Ajustes con los que se ejecuta UNA descarga (copia inmutable de {@link DownloadPrefs}). */
public final class DownloadOptions {
    public final String audioFormat;
    public final String audioQuality;
    public final boolean embedThumbnail;
    public final boolean embedMetadata;
    public final int maxHeight;
    public final String container;
    public final boolean subtitles;
    public final String subLangs;
    public final boolean playlist;
    public final String rateLimit;

    public DownloadOptions(String audioFormat, String audioQuality, boolean embedThumbnail,
                           boolean embedMetadata, int maxHeight, String container, boolean subtitles,
                           String subLangs, boolean playlist, String rateLimit) {
        this.audioFormat = audioFormat;
        this.audioQuality = audioQuality;
        this.embedThumbnail = embedThumbnail;
        this.embedMetadata = embedMetadata;
        this.maxHeight = maxHeight;
        this.container = container;
        this.subtitles = subtitles;
        this.subLangs = subLangs;
        this.playlist = playlist;
        this.rateLimit = rateLimit;
    }
}
