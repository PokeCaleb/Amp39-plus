package com.amp39.player.downloads;

/** Una descarga de la cola. Los campos que cambian mientras descarga son volatile (varios hilos). */
public final class DownloadItem {

    public enum Status { QUEUED, DOWNLOADING, PROCESSING, COMPLETED, FAILED, CANCELED }

    public final long id;
    public final String url;
    public final boolean video;
    public final DownloadOptions options;

    public volatile Status status = Status.QUEUED;
    public volatile String title;
    public volatile int progress = 0;       // 0-100
    public volatile long etaSeconds = -1;
    public volatile String error;
    /** Miniatura: dirección web o ruta de un archivo local (null si aún no se conoce). */
    public volatile String thumbnail;
    /** Dirección (content://) del archivo guardado, para compartirlo; null si aún no existe. */
    public volatile String fileUri;
    public volatile boolean cancelRequested = false;
    public volatile String processId;
    /** Sube con cada reintento: así un intento anterior sabe que ya no manda. */
    public volatile int attempt = 0;
    /** Cuándo se añadió o terminó (milisegundos); se muestra en el historial. */
    public volatile long date = System.currentTimeMillis();

    public DownloadItem(long id, String url, boolean video, DownloadOptions options) {
        this.id = id;
        this.url = url;
        this.video = video;
        this.options = options;
        this.title = url;
    }

    public boolean isActive() {
        return status == Status.QUEUED || status == Status.DOWNLOADING || status == Status.PROCESSING;
    }

    public boolean isFinished() { return !isActive(); }
}
