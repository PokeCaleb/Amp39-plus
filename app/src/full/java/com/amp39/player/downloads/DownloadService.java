package com.amp39.player.downloads;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.SystemClock;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.amp39.player.R;
import com.amp39.player.utils.FolderPrefs;
import com.amp39.player.utils.FolderPrefs.Kind;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio en primer plano que ejecuta la cola de descargas aunque la app se cierre.
 * Muestra una notificación con el progreso y un botón para cancelar.
 */
public class DownloadService extends Service {

    private static final String CHANNEL_ID = "amp39_downloads";
    private static final int NOTIF_ID = 7001;
    private static final String ACTION_CANCEL_ALL = "com.amp39.player.action.CANCEL_DOWNLOADS";
    private static final Pattern DESTINATION = Pattern.compile("Destination:\\s*(.+)$");

    public static void start(Context ctx) {
        ContextCompat.startForegroundService(ctx, new Intent(ctx, DownloadService.class));
    }

    private final DownloadQueue queue = DownloadQueue.getInstance();
    private ExecutorService executor;
    private final Object lock = new Object();
    private int active = 0;
    private long lastNotificationAt = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        queue.load(this);
        cleanLeftovers();
        executor = Executors.newFixedThreadPool(3);
    }

    private static boolean leftoversCleaned = false;

    /** Una vez por proceso, antes de lanzar descargas: borra restos de ejecuciones anteriores. */
    private void cleanLeftovers() {
        if (leftoversCleaned) return;
        leftoversCleaned = true;
        deleteRecursively(new File(getCacheDir(), "dl"));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Debe llamarse a startForeground enseguida tras arrancar un servicio en primer plano.
        ServiceCompat.startForeground(this, NOTIF_ID, buildProgressNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (intent != null && ACTION_CANCEL_ALL.equals(intent.getAction())) queue.cancelAll(this);
        pump();
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        if (executor != null) executor.shutdownNow();
        super.onDestroy();
    }

    /** Lanza descargas pendientes hasta el límite de simultáneas; si ya no hay trabajo, se detiene. */
    private void pump() {
        synchronized (lock) {
            int limit = DownloadPrefs.concurrent(this);
            while (active < limit) {
                final DownloadItem item = queue.nextQueued();
                if (item == null) break;
                active++;
                final int attempt = item.attempt;
                executor.execute(() -> runItem(item, attempt));
            }
            if (active == 0 && !queue.hasActive()) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
        }
    }

    private void runItem(DownloadItem item, int attempt) {
        // Nombre único por intento: nunca se comparten carpetas ni procesos con descargas
        // anteriores (los id vuelven a empezar en 1 cada vez que se abre la app).
        final String runId = UUID.randomUUID().toString();
        final File work = new File(getCacheDir(), "dl/" + runId);
        final String processId = "amp39-" + runId;
        work.mkdirs();
        item.processId = processId;
        queue.publish();
        final DownloadProgress tracker = new DownloadProgress();
        try {
            if (queue.isStopped(item, attempt)) throw new IOException("Cancelada");
            final long startedAt = SystemClock.elapsedRealtime();
            final DownloadEngine.Progress onProgress = (percent, eta, line) -> {
                // Para medir en qué fase se va el tiempo (Logcat, etiqueta Amp39DL).
                if (line != null && !line.isEmpty() && !line.startsWith("[download] ")
                        || (line != null && line.contains("Destination"))) {
                    android.util.Log.i("Amp39DL", "+" + (SystemClock.elapsedRealtime() - startedAt)
                            + " ms  " + (line.length() > 140 ? line.substring(0, 140) : line));
                }
                // Cubre una cancelación pedida antes de que el proceso quedara registrado.
                if (queue.isStopped(item, attempt)) {
                    DownloadEngine.cancel(processId);
                    return;
                }
                tracker.update(line);
                DownloadItem.Status before = item.status;
                queue.setStatusIfRunning(item, attempt, tracker.isProcessing()
                        ? DownloadItem.Status.PROCESSING : DownloadItem.Status.DOWNLOADING);
                item.progress = tracker.percent();
                item.etaSeconds = eta;
                captureTitle(item, line);
                boolean thumbFound = captureThumbnail(item, work);
                updateProgressNotification();
                // Esta función corre en el hilo que lee la salida de yt-dlp: no hay que frenarla
                // con trabajo de más. La lista se refresca como máximo 4 veces por segundo.
                long now = SystemClock.elapsedRealtime();
                if (thumbFound || before != item.status || now - lastPublishAt > 250) {
                    lastPublishAt = now;
                    queue.publish();
                }
            };
            boolean fast = DownloadPrefs.fastDownload(this) && DownloadEngine.isAria2Ready();
            // Si el enlace se está analizando, se espera ese resultado en vez de repetir el análisis.
            DownloadEngine.awaitAnalysis(item.url, 90_000);
            if (queue.isStopped(item, attempt)) throw new IOException("Cancelada");
            boolean reuse = DownloadEngine.hasFreshInfo(this, item);
            android.util.Log.i("Amp39DL", "Análisis reutilizado: " + reuse);
            // Del más rápido al más seguro: con el análisis ya hecho y aria2c; si algo falla se
            // reintenta con otro método (nuevo análisis, y por último el descargador normal).
            // Cada plan: {aria2c, reusar análisis, cliente sin JavaScript}.
            java.util.List<boolean[]> plans = new java.util.ArrayList<>();
            if (reuse) plans.add(new boolean[]{fast, true, false});
            plans.add(new boolean[]{fast, false, false});
            if (fast) plans.add(new boolean[]{false, false, false});
            Exception failure = null;
            for (int i = 0; i < plans.size(); i++) {
                if (i > 0) {
                    if (queue.isStopped(item, attempt)) break;
                    File[] leftovers = work.listFiles();
                    if (leftovers != null) for (File x : leftovers) deleteRecursively(x);
                    tracker.reset();
                }
                try {
                    DownloadEngine.run(this, item, processId, work, plans.get(i)[0], plans.get(i)[1], plans.get(i)[2], onProgress);
                    failure = null;
                    break;
                } catch (Exception e) {
                    failure = e;
                }
            }
            android.util.Log.i("Amp39DL", "Caché yt-dlp: " + DownloadEngine.cacheSummary());
            android.util.Log.i("Amp39DL", "Descarga terminada en "
                    + (SystemClock.elapsedRealtime() - startedAt) + " ms");
            if (failure != null) throw failure;
            if (!queue.setStatusIfRunning(item, attempt, DownloadItem.Status.PROCESSING)) {
                throw new IOException("Cancelada");
            }
            queue.publish();
            List<File> outputs = DownloadEngine.collectOutputs(work, item.video);
            if (outputs.isEmpty()) throw new IOException("La descarga no generó ningún archivo.");

            String tree = FolderPrefs.getUri(this, item.video ? Kind.VIDEO_DOWNLOADS : Kind.MUSIC_DOWNLOADS);
            if (tree == null) throw new IOException("No hay carpeta de destino. Elígela en Ajustes › Carpetas.");
            // La miniatura se guarda de forma permanente para mostrarla en el historial.
            File thumb = DownloadEngine.findThumbnail(work, outputs.size() == 1
                    ? stripExtension(outputs.get(0).getName()) : null, false);
            keepThumbnail(item, thumb);
            for (File f : outputs) {
                android.net.Uri saved = SafSaver.copyToTree(this, tree, f, () -> queue.isStopped(item, attempt));
                item.title = stripExtension(f.getName());
                if (saved != null) item.fileUri = saved.toString();
                if (!item.video) {
                    File own = DownloadEngine.findThumbnail(work, stripExtension(f.getName()), false);
                    saveSongCover(saved, own != null ? own : thumb);
                }
            }
            if (!queue.setStatusIfRunning(item, attempt, DownloadItem.Status.COMPLETED)) {
                throw new IOException("Cancelada");
            }
            item.progress = 100;

            notifyFinished(item, true);
        } catch (Exception e) {
            // Si fue cancelada, cancel() ya fijó el estado; si hubo reintento, no tocarlo.
            if (queue.setStatusIfRunning(item, attempt, DownloadItem.Status.FAILED)) {
                item.error = friendlyError(e);
                notifyFinished(item, false);
            }
        } finally {
            deleteRecursively(work);
            queue.save(this);
            synchronized (lock) { active--; }
            queue.publish();
            pump();
        }
    }

    // ── Textos ────────────────────────────────────────────────────────────────

    /** Toma el nombre del archivo de la línea "[download] Destination: ..." para mostrarlo como título. */
    private void captureTitle(DownloadItem item, String line) {
        if (line == null || !item.title.equals(item.url)
                || DownloadProgress.isAuxiliaryFile(line)) return;
        Matcher m = DESTINATION.matcher(line.trim());
        if (!m.find()) return;
        String name = stripExtension(new File(m.group(1)).getName()).replaceAll("\\.f\\d+$", "");
        if (!name.isEmpty()) item.title = name;
    }

    private long lastPublishAt = 0L;

    /** Busca la miniatura que yt-dlp baja al inicio y la muestra mientras dura la descarga. */
    private boolean captureThumbnail(DownloadItem item, File work) {
        String current = item.thumbnail;
        if (current != null) return false;                    // ya hay una (de la vista previa o local)
        long now = SystemClock.elapsedRealtime();
        if (now - lastThumbCheckAt < 500) return false;
        lastThumbCheckAt = now;
        File t = DownloadEngine.findThumbnail(work, null, true);
        if (t == null) return false;
        item.thumbnail = t.getAbsolutePath();
        return true;
    }

    private long lastThumbCheckAt = 0L;

    /** Copia la miniatura a un lugar permanente (la carpeta de trabajo se borra al terminar). */
    private void keepThumbnail(DownloadItem item, File thumb) {
        if (thumb == null) return;
        File dir = new File(getFilesDir(), "dl_thumbs");
        if (!dir.exists() && !dir.mkdirs()) return;
        int dot = thumb.getName().lastIndexOf('.');
        String ext = dot >= 0 ? thumb.getName().substring(dot) : ".jpg";
        File out = new File(dir, "t_" + System.currentTimeMillis() + "_" + item.id + ext);
        if (copyFile(thumb, out)) item.thumbnail = out.getAbsolutePath();
    }

    /**
     * Deja la carátula lista para la app con el nombre que usa la biblioteca. Así la canción la
     * muestra aunque el formato (por ejemplo .opus) no pueda llevarla incrustada.
     */
    private void saveSongCover(android.net.Uri saved, File thumb) {
        if (saved == null || thumb == null) return;
        try {
            String docId = android.provider.DocumentsContract.getDocumentId(saved);
            long songId = com.amp39.player.data.repository.MusicRepository.predictSongId(docId);
            File dir = new File(getFilesDir(), "covers");
            if (!dir.exists() && !dir.mkdirs()) return;
            copyFile(thumb, new File(dir, "cover_" + songId + ".jpg"));
        } catch (Exception ignored) {}
    }

    private static boolean copyFile(File from, File to) {
        try (java.io.InputStream in = new java.io.FileInputStream(from);
             java.io.OutputStream out = new java.io.FileOutputStream(to)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return true;
        } catch (IOException e) {
            to.delete();
            return false;
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private String friendlyError(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage().trim() : e.toString();
        int idx = msg.lastIndexOf("ERROR:");
        if (idx >= 0) msg = msg.substring(idx).trim();
        if (msg.length() > 220) msg = msg.substring(0, 220) + "…";
        boolean fromYtDlp = msg.contains("ERROR");
        return fromYtDlp ? msg + "\n" + getString(R.string.dl_error_hint) : msg;
    }

    private static void deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursively(c);
        f.delete();
    }

    // ── Notificaciones ────────────────────────────────────────────────────────

    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.dl_channel_name), NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }

    private Notification buildProgressNotification() {
        int running = 0;
        DownloadItem current = null;
        List<DownloadItem> list = queue.getItems().getValue();
        if (list != null) {
            for (DownloadItem it : list) {
                if (it.status == DownloadItem.Status.DOWNLOADING || it.status == DownloadItem.Status.PROCESSING) {
                    running++;
                    if (current == null) current = it;
                }
            }
        }
        Intent cancel = new Intent(this, DownloadService.class).setAction(ACTION_CANCEL_ALL);
        PendingIntent cancelPi = PendingIntent.getService(this, 1, cancel,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, getString(R.string.dl_cancel_all), cancelPi);
        if (current != null) {
            b.setContentTitle(running > 1 ? getString(R.string.dl_notif_many, running) : current.title)
                    .setContentText(getString(R.string.dl_notif_progress, current.progress))
                    .setProgress(100, current.progress, current.progress <= 0);
        } else {
            b.setContentTitle(getString(R.string.dl_notif_preparing)).setProgress(0, 0, true);
        }
        return b.build();
    }

    private void updateProgressNotification() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastNotificationAt < 1000) return;   // máximo una actualización por segundo
        lastNotificationAt = now;
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, buildProgressNotification());
        } catch (SecurityException ignored) {
            // sin permiso de notificaciones (Android 13+): la descarga sigue igual
        }
    }

    private void notifyFinished(DownloadItem item, boolean ok) {
        try {
            Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(getString(ok ? R.string.dl_notif_done : R.string.dl_notif_failed))
                    .setContentText(item.title)
                    .setAutoCancel(true)
                    .build();
            NotificationManagerCompat.from(this).notify(NOTIF_ID + 1 + (int) (item.id % 1000), n);
        } catch (SecurityException ignored) {}
    }
}
