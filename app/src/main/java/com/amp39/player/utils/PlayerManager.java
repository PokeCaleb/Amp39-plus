package com.amp39.player.utils;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.data.service.MusicService;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Singleton managing playback state and MediaController connection.
 *
 * Key responsibility for covers:
 * - playSong() builds MediaItems with artworkUri pointing to the local cover file
 *   (or the MediaStore album art URI if no custom cover exists).
 * - updateCurrentSongCover() replaces the current MediaItem in-place with updated
 *   metadata so Media3 refreshes the notification artwork immediately.
 */
public class PlayerManager {

    private static volatile PlayerManager INSTANCE;

    private MediaController controller;
    private ListenableFuture<MediaController> controllerFuture;

    private final MutableLiveData<Boolean> isPlaying    = new MutableLiveData<>(false);
    private final MutableLiveData<Song>    currentSong  = new MutableLiveData<>();
    private final MutableLiveData<Integer> currentIndex = new MutableLiveData<>(-1);

    private List<Song> queue      = new ArrayList<>();
    private int        queueIndex = -1;
    /** Copia observable de la cola (la usa la pantalla "Cola"). */
    private final MutableLiveData<List<Song>> queueLive = new MutableLiveData<>(new ArrayList<>());

    // Temporizador de apagado: -1 = desactivado, -2 = al terminar la canción, >=0 = ms restantes.
    private final MutableLiveData<Long> sleepRemaining = new MutableLiveData<>(-1L);
    private long sleepEndAt = 0L;                 // SystemClock.elapsedRealtime() de vencimiento
    private boolean sleepAtEndOfTrack = false;
    private static final long SLEEP_FADE_MS = 10_000L;

    private boolean restoreAttempted = false;

    private boolean shuffleOn  = false;
    private int     repeatMode = Player.REPEAT_MODE_OFF;
    /** Copias observables de los dos modos (las usa la pantalla del reproductor). */
    private final MutableLiveData<Boolean> shuffleLive = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> repeatLive =
            new MutableLiveData<>(Player.REPEAT_MODE_OFF);

    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();

    private Context appContext;
    // Errores de reproducción seguidos: evita saltar en bucle por toda la cola si todo falla.
    private int errorStreak = 0;

    private PlayerManager() {}

    public static PlayerManager getInstance() {
        if (INSTANCE == null) {
            synchronized (PlayerManager.class) {
                if (INSTANCE == null) INSTANCE = new PlayerManager();
            }
        }
        return INSTANCE;
    }

    public void connect(Context context) {
        appContext = context.getApplicationContext();
        if (controller != null && controller.isConnected()) return;
        // Ya hay una conexión en curso: no crear un segundo controlador.
        if (controllerFuture != null && !controllerFuture.isDone()) return;
        SessionToken token = new SessionToken(
                appContext, new ComponentName(appContext, MusicService.class));
        controllerFuture = new MediaController.Builder(appContext, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
                attachListeners();
                syncFromController();
                restoreSavedQueue();
            } catch (Exception e) {
                android.util.Log.w("PlayerManager", "No se pudo conectar al servicio", e);
            }
        }, MoreExecutors.directExecutor());
    }

    private void attachListeners() {
        controller.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean playing) {
                isPlaying.postValue(playing);
                if (playing) {
                    errorStreak = 0;
                    mainHandler.removeCallbacks(positionSaver);
                    mainHandler.postDelayed(positionSaver, POSITION_SAVE_MS);
                } else {
                    mainHandler.removeCallbacks(positionSaver);
                }
                persistState();
                refreshWidget(playing);
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED && sleepAtEndOfTrack) finishSleep();
            }

            @Override
            public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                if (controller == null) return;
                // "Al terminar la canción": cuando pasa sola a la siguiente (o se repite), se pausa.
                if (sleepAtEndOfTrack
                        && (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                        || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
                    finishSleep();
                }
                if (mediaItem == null || controller.getMediaItemCount() == 0) {
                    // Cola vacía (por ejemplo, se eliminó la última canción).
                    queue = new ArrayList<>();
                    publishQueue();
                    queueIndex = -1;
                    currentSong.postValue(null);
                    currentIndex.postValue(-1);
                    return;
                }
                int idx = controller.getCurrentMediaItemIndex();
                if (idx >= 0 && idx < queue.size()) {
                    queueIndex = idx;
                    currentSong.postValue(queue.get(idx));
                    currentIndex.postValue(idx);
                    persistState();
                    refreshWidget(controller.isPlaying());
                }
            }

            @Override
            public void onShuffleModeEnabledChanged(boolean enabled) {
                updateShuffle(enabled);
                persistState();
            }

            @Override
            public void onRepeatModeChanged(int mode) {
                updateRepeat(mode);
                persistState();
            }

            /**
             * Antes un archivo faltante/corrupto detenía la reproducción sin avisar.
             * Ahora se informa y se salta a la siguiente canción (con tope para no
             * recorrer la cola entera en bucle si todas fallan).
             */
            @Override
            public void onPlayerError(PlaybackException error) {
                errorStreak++;
                Song failed = currentSong.getValue();
                if (appContext != null) {
                    android.widget.Toast.makeText(appContext,
                            "No se pudo reproducir"
                                    + (failed != null ? ": " + failed.getDisplayTitle() : ""),
                            android.widget.Toast.LENGTH_SHORT).show();
                }
                if (controller == null) return;
                if (errorStreak < Math.max(1, queue.size()) && controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem();
                    controller.prepare();
                    controller.play();
                }
            }
        });
    }

    /**
     * Si el servicio sigue vivo con una cola cargada pero este proceso se recreó, la cola
     * en memoria está vacía y la UI quedaría desincronizada. Se reconstruye desde la base.
     */
    private void syncFromController() {
        if (controller == null) return;
        updateShuffle(controller.getShuffleModeEnabled());
        updateRepeat(controller.getRepeatMode());
        isPlaying.postValue(controller.isPlaying());

        int count = controller.getMediaItemCount();
        if (count == 0 || !queue.isEmpty() || appContext == null) return;

        final List<Long> ids = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                ids.add(Long.parseLong(controller.getMediaItemAt(i).mediaId));
            }
        } catch (NumberFormatException e) {
            return;
        }

        MusicRepository.getInstance(appContext).getSongsByIdsAsync(ids, rebuilt -> {
            // null = la cola del servicio no coincide con la base: no se adivina.
            if (rebuilt == null || controller == null || !queue.isEmpty()
                    || controller.getMediaItemCount() != rebuilt.size()) return;
            queue = new ArrayList<>(rebuilt);
            publishQueue();
            int i = controller.getCurrentMediaItemIndex();
            if (i >= 0 && i < queue.size()) {
                queueIndex = i;
                currentSong.setValue(queue.get(i));
                currentIndex.setValue(i);
            }
        });
    }

    /**
     * Apaga la app por completo: pide al servicio detener la música y cerrar el proceso, y quita
     * la tarea de "recientes". Es lo único que detiene la música tras cerrar la app.
     */
    public void shutdownApp(android.app.Activity activity) {
        persistState();   // guarda la posición exacta para retomar al volver a abrir
        Context ctx = activity.getApplicationContext();
        ctx.startService(new android.content.Intent(ctx, MusicService.class)
                .setAction(MusicService.ACTION_SHUTDOWN));
        activity.finishAndRemoveTask();
    }

    public void release() {
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
    }

    // ── Playback ──────────────────────────────────────────────────────────────

    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    /**
     * FIX de rendimiento: antes, el bucle que arma un MediaItem por cada canción
     * de la cola (buildMediaItem() → resolveArtworkUri(), que hace un
     * File.exists() por canción para resolver la carátula) se ejecutaba de forma
     * SÍNCRONA en el hilo principal, cada vez que tocabas cualquier canción de
     * una lista — no solo al usar los botones de siguiente/anterior (esos usan
     * seekToNextMediaItem()/seekToPreviousMediaItem() sobre la cola ya armada,
     * eso sí era rápido). En listas grandes (cientos de canciones), esos
     * cientos de comprobaciones de archivo bloqueaban el hilo principal el
     * tiempo suficiente para sentirse como un retraso antes de que sonara la
     * canción. Ahora el armado ocurre en segundo plano, y solo se vuelve al
     * hilo principal para hablar con el MediaController (Media3 lo exige).
     */
    public void playSong(Song song, List<Song> songs) {
        if (controller == null) return;

        queue = new ArrayList<>(songs);
        sourcePlaylistId = -1;
        publishQueue();
        // Use ID comparison — Song has no equals() override so indexOf()
        // compares object references and returns -1 when lists are different instances.
        int idx = -1;
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).getId() == song.getId()) { idx = i; break; }
        }
        if (idx == -1) idx = 0;
        final int finalIdx = idx;
        queueIndex = idx;

        bgExecutor.execute(() -> {
            List<MediaItem> items = new ArrayList<>();
            for (Song s : songs) {
                items.add(buildMediaItem(s));
            }
            mainHandler.post(() -> {
                if (controller == null) return;
                controller.setMediaItems(items, finalIdx, 0L);
                controller.prepare();
                controller.play();

                currentSong.postValue(song);
                currentIndex.postValue(finalIdx);
                isPlaying.postValue(true);
            });
        });
    }

    /**
     * Called after the user changes the cover of the currently playing song.
     * Updates the MediaItem metadata in-place so the notification artwork
     * refreshes without interrupting playback.
     */
    public void updateCurrentSongCover(Song song) {
        if (controller == null) return;
        int idx = -1;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).getId() == song.getId()) { idx = i; break; }
        }
        if (idx < 0) return;

        queue.set(idx, song);
        publishQueue();

        // Reemplazar el ítem que se está reproduciendo puede reiniciarlo desde 0:
        // se guarda la posición y el estado, y se restauran después.
        boolean isCurrent = idx == controller.getCurrentMediaItemIndex();
        long pos = isCurrent ? controller.getCurrentPosition() : 0L;
        boolean playWhenReady = controller.getPlayWhenReady();

        controller.replaceMediaItem(idx, buildMediaItem(song));

        if (isCurrent) {
            if (pos > 0) controller.seekTo(idx, pos);
            controller.setPlayWhenReady(playWhenReady);
            currentSong.postValue(song);
        }
    }

    /**
     * Quita una canción de la cola (p. ej. al eliminarla de la app). Si era la que
     * sonaba, pasa a la siguiente; si era la única, se detiene la reproducción.
     */
    public void removeFromQueue(long songId) {
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).getId() == songId) { removeAt(i); return; }
        }
    }

    /** Quita la canción que está en la posición {@code idx} de la cola. */
    public void removeAt(int idx) {
        if (controller == null || idx < 0 || idx >= queue.size()) return;

        boolean wasCurrent = idx == controller.getCurrentMediaItemIndex();
        List<Song> newQueue = new ArrayList<>(queue);
        newQueue.remove(idx);
        // La cola local se actualiza ANTES para que los callbacks vean índices coherentes.
        queue = newQueue;
        publishQueue();
        if (idx < queueIndex) { queueIndex--; currentIndex.postValue(queueIndex); }

        controller.removeMediaItem(idx);

        if (newQueue.isEmpty()) {
            controller.stop();
            controller.clearMediaItems();
            queueIndex = -1;
            currentSong.postValue(null);
            currentIndex.postValue(-1);
            isPlaying.postValue(false);
            if (appContext != null) QueueStore.clear(appContext);
            refreshWidget(false);
            return;
        } else if (wasCurrent && idx >= newQueue.size()) {
            // Se quitó la última: quedarse en la nueva última, en pausa.
            controller.seekTo(newQueue.size() - 1, 0L);
            controller.pause();
        }
        persistState();
    }

    /** Mueve una canción dentro de la cola (arrastrar y soltar). */
    public void moveInQueue(int from, int to) {
        if (controller == null || from == to || from < 0 || to < 0
                || from >= queue.size() || to >= queue.size()) return;
        List<Song> newQueue = new ArrayList<>(queue);
        Song moved = newQueue.remove(from);
        newQueue.add(to, moved);
        queue = newQueue;

        // Dónde queda la canción actual tras el movimiento.
        int cur = queueIndex;
        if (cur == from) cur = to;
        else if (from < cur && to >= cur) cur--;
        else if (from > cur && to <= cur) cur++;
        queueIndex = cur;

        controller.moveMediaItem(from, to);
        publishQueue();
        currentIndex.postValue(queueIndex);
        persistState();
    }

    // ── Cola enlazada a una lista de reproducción ─────────────────────────────

    /** Id de la lista de reproducción que originó la cola actual (-1 si ninguna). */
    private long sourcePlaylistId = -1;

    /** Reproduce {@code songs} como cola enlazada a la lista {@code playlistId}. */
    public void playPlaylist(long playlistId, Song song, List<Song> songs) {
        playSong(song, songs);
        sourcePlaylistId = playlistId;
    }

    /**
     * Si la cola actual viene de esa lista y su orden/contenido cambió, ajusta la cola con
     * movimientos puntuales: la canción que suena no se interrumpe.
     */
    public void syncPlaylistOrder(long playlistId, List<Song> target) {
        if (controller == null || target == null || sourcePlaylistId != playlistId
                || queue.isEmpty()) return;

        boolean same = target.size() == queue.size();
        for (int i = 0; same && i < target.size(); i++) {
            same = target.get(i).getId() == queue.get(i).getId();
        }
        if (same) return;

        java.util.Set<Long> wanted = new java.util.HashSet<>();
        for (Song s : target) wanted.add(s.getId());
        long currentId = queueIndex >= 0 && queueIndex < queue.size()
                ? queue.get(queueIndex).getId() : -1;

        // 1) Quitar de la cola lo que ya no está en la lista (la que suena se conserva).
        for (int i = queue.size() - 1; i >= 0; i--) {
            long id = queue.get(i).getId();
            if (!wanted.contains(id) && id != currentId) removeAt(i);
        }
        if (queue.isEmpty()) return;

        // 2) Insertar las nuevas en su posición y 3) reordenar con mover(from, to).
        java.util.Set<Long> inQueue = new java.util.HashSet<>();
        for (Song s : queue) inQueue.add(s.getId());
        for (int i = 0; i < target.size(); i++) {
            Song t = target.get(i);
            if (inQueue.contains(t.getId())) continue;
            int pos = Math.min(i, queue.size());
            List<Song> newQueue = new ArrayList<>(queue);
            newQueue.add(pos, t);
            queue = newQueue;
            if (pos <= queueIndex) queueIndex++;
            controller.addMediaItem(pos, buildMediaItem(t));
            inQueue.add(t.getId());
        }
        int n = Math.min(target.size(), queue.size());
        for (int i = 0; i < n; i++) {
            long want = target.get(i).getId();
            if (queue.get(i).getId() == want) continue;
            int j = -1;
            for (int k = i + 1; k < queue.size(); k++) {
                if (queue.get(k).getId() == want) { j = k; break; }
            }
            if (j != -1) moveInQueue(j, i);
        }
        publishQueue();
        currentIndex.postValue(queueIndex);
        persistState();
    }

    /** Salta a una posición de la cola y reproduce. */
    public void playQueueIndex(int index) {
        if (controller == null || index < 0 || index >= queue.size()) return;
        controller.seekTo(index, 0L);
        controller.prepare();
        controller.play();
    }

    /** "Reproducir a continuación": la inserta justo después de la actual. */
    public void addNext(Song song) {
        if (controller == null) return;
        if (queue.isEmpty()) {
            playSong(song, Collections.singletonList(song));
            return;
        }
        int pos = Math.min(Math.max(queueIndex + 1, 0), queue.size());
        List<Song> newQueue = new ArrayList<>(queue);
        newQueue.add(pos, song);
        queue = newQueue;
        controller.addMediaItem(pos, buildMediaItem(song));
        publishQueue();
        persistState();
    }

    /** "Agregar a la cola": la pone al final. */
    public void addToEnd(Song song) {
        if (controller == null) return;
        if (queue.isEmpty()) {
            playSong(song, Collections.singletonList(song));
            return;
        }
        List<Song> newQueue = new ArrayList<>(queue);
        newQueue.add(song);
        queue = newQueue;
        controller.addMediaItem(buildMediaItem(song));
        publishQueue();
        persistState();
    }

    /** Actualiza el widget de la pantalla de inicio con la canción actual. */
    private void refreshWidget(boolean playing) {
        if (appContext == null) return;
        Song s = (queueIndex >= 0 && queueIndex < queue.size()) ? queue.get(queueIndex) : null;
        com.amp39.player.ui.widget.PlayerWidgetProvider.refresh(appContext, s, playing);
    }

    private void publishQueue() {
        queueLive.postValue(new ArrayList<>(queue));
    }

    // ── Guardar / restaurar la cola ───────────────────────────────────────────

    private static final long POSITION_SAVE_MS = 10_000L;
    private final Runnable positionSaver = new Runnable() {
        @Override public void run() {
            persistState();
            if (controller != null && controller.isPlaying()) {
                mainHandler.postDelayed(this, POSITION_SAVE_MS);
            }
        }
    };

    /** Guarda cola, canción actual, posición y modos para retomar después. */
    public void persistState() {
        if (controller == null || appContext == null || queue.isEmpty()) return;
        List<Long> ids = new ArrayList<>(queue.size());
        for (Song s : queue) ids.add(s.getId());
        QueueStore.save(appContext, ids, controller.getCurrentMediaItemIndex(),
                controller.getCurrentPosition(), shuffleOn, repeatMode);
    }

    /**
     * Al abrir la app sin nada cargado en el servicio, recupera la última cola: queda lista
     * (en pausa) en la canción y posición donde se dejó. Las canciones que ya no existen se omiten.
     */
    private void restoreSavedQueue() {
        if (restoreAttempted || controller == null || appContext == null) return;
        restoreAttempted = true;
        if (controller.getMediaItemCount() > 0 || !queue.isEmpty()) return;

        final QueueStore.Saved saved = QueueStore.load(appContext);
        if (saved == null) return;

        MusicRepository.getInstance(appContext).getSongsByIdsAsync(saved.ids, true, found -> {
            if (found == null || found.isEmpty() || controller == null
                    || controller.getMediaItemCount() > 0 || !queue.isEmpty()) return;

            long savedCurrentId = (saved.index >= 0 && saved.index < saved.ids.size())
                    ? saved.ids.get(saved.index) : -1L;
            int newIdx = -1;
            for (int i = 0; i < found.size(); i++) {
                if (found.get(i).getId() == savedCurrentId) { newIdx = i; break; }
            }
            final boolean sameSong = newIdx >= 0;
            if (!sameSong) {
                // La canción guardada ya no existe: se continúa con la primera que sigue y exista.
                Set<Long> present = new HashSet<>();
                for (Song s : found) present.add(s.getId());
                for (int k = Math.max(saved.index, 0); k < saved.ids.size() && newIdx < 0; k++) {
                    if (!present.contains(saved.ids.get(k))) continue;
                    for (int i = 0; i < found.size(); i++) {
                        if (found.get(i).getId() == saved.ids.get(k)) { newIdx = i; break; }
                    }
                }
                if (newIdx < 0) newIdx = 0;
            }
            final int startIdx = newIdx;
            final long startPos = sameSong ? saved.positionMs : 0L;

            bgExecutor.execute(() -> {
                List<MediaItem> items = new ArrayList<>();
                for (Song s : found) items.add(buildMediaItem(s));
                mainHandler.post(() -> {
                    if (controller == null || controller.getMediaItemCount() > 0
                            || !queue.isEmpty()) return;
                    queue = new ArrayList<>(found);
                    queueIndex = startIdx;
                    publishQueue();
                    updateShuffle(saved.shuffle);
                    updateRepeat(saved.repeat);
                    controller.setShuffleModeEnabled(saved.shuffle);
                    controller.setRepeatMode(saved.repeat);
                    controller.setMediaItems(items, startIdx, startPos);
                    controller.prepare();   // listo para reproducir, pero en pausa
                    currentSong.setValue(found.get(startIdx));
                    currentIndex.setValue(startIdx);
                    refreshWidget(false);
                });
            });
        });
    }

    // ── Temporizador de apagado ───────────────────────────────────────────────

    private final Runnable sleepTick = new Runnable() {
        @Override public void run() {
            if (sleepEndAt <= 0L) return;
            long left = sleepEndAt - android.os.SystemClock.elapsedRealtime();
            if (left <= 0L) { finishSleep(); return; }
            sleepRemaining.setValue(left);
            // Últimos segundos: baja el volumen poco a poco en vez de cortar de golpe.
            if (controller != null && left <= SLEEP_FADE_MS) {
                controller.setVolume(Math.max(0f, left / (float) SLEEP_FADE_MS));
            }
            mainHandler.postDelayed(this, left <= SLEEP_FADE_MS ? 250L : 1000L);
        }
    };

    /** Pausa la música dentro de {@code minutes} minutos (con fundido de salida). */
    public void startSleepTimer(int minutes) {
        cancelSleepTimer();
        long ms = Math.max(1, minutes) * 60_000L;
        sleepEndAt = android.os.SystemClock.elapsedRealtime() + ms;
        sleepRemaining.setValue(ms);
        mainHandler.post(sleepTick);
    }

    /** Pausa cuando termine la canción que suena ahora. */
    public void startSleepAtEndOfTrack() {
        cancelSleepTimer();
        sleepAtEndOfTrack = true;
        sleepRemaining.setValue(-2L);
    }

    public void cancelSleepTimer() {
        mainHandler.removeCallbacks(sleepTick);
        sleepEndAt = 0L;
        sleepAtEndOfTrack = false;
        if (controller != null) controller.setVolume(1f);
        sleepRemaining.setValue(-1L);
    }

    private void finishSleep() {
        mainHandler.removeCallbacks(sleepTick);
        sleepEndAt = 0L;
        sleepAtEndOfTrack = false;
        if (controller != null) {
            controller.pause();
            controller.setVolume(1f);
        }
        sleepRemaining.postValue(-1L);
    }

    public LiveData<Long> getSleepRemaining() { return sleepRemaining; }

    /**
     * Igual que updateCurrentSongCover() — buildMediaItem() ya reconstruye TODOS
     * los metadatos (título, artista, carátula), así que sirve para cualquier
     * cambio. Se agrega con este nombre para usarlo tras renombrar una canción:
     * antes, renombrar la canción que se está reproduciendo no actualizaba la
     * notificación/pantalla de bloqueo hasta el siguiente cambio de pista.
     */
    public void updateCurrentSongMetadata(Song song) {
        updateCurrentSongCover(song);
    }

    /**
     * Builds a MediaItem for a Song, embedding the correct artworkUri so that
     * DefaultMediaNotificationProvider can load it into the notification.
     *
     * Priority:
     *   1. Local file path  (set by user via cover picker, stored in filesDir/covers/)
     *   2. MediaStore album art URI (embedded in the audio file)
     */
    private MediaItem buildMediaItem(Song song) {
        Uri artworkUri = resolveArtworkUri(song);

        return new MediaItem.Builder()
                .setUri(Uri.parse(song.getPath()))
                .setMediaId(String.valueOf(song.getId()))
                .setMediaMetadata(new MediaMetadata.Builder()
                        // FIX: usaba el título ORIGINAL del archivo — una canción
                        // renombrada seguía mostrando su nombre viejo en la
                        // notificación, pantalla de bloqueo, Bluetooth del auto, etc.
                        .setTitle(song.getDisplayTitle())
                        .setArtist(song.getArtist())
                        .setAlbumTitle(song.getAlbum())
                        .setArtworkUri(artworkUri)
                        .build())
                .build();
    }

    /**
     * Returns the best URI for artwork:
     * - If customCoverPath is an absolute file path → file:// URI
     * - If customCoverPath is already a URI string   → parse it
     * - Otherwise                                    → MediaStore album art URI
     *
     * FIX: la URI de albumart usa ALBUM_ID, que en songs escaneados por MediaStore
     * coincide con song.getId() solo por casualidad. Para ser seguros usamos el
     * customCoverPath cuando existe; el fallback apunta al albumart por ID de álbum
     * que en MediaStore se obtiene de ALBUM_ID. Como Song no almacena albumId,
     * la fallback URI queda como intento best-effort por id.
     */
    private Uri resolveArtworkUri(Song song) {
        String cp = song.getCustomCoverPath();
        if (cp != null && !cp.isEmpty()) {
            if (cp.startsWith("/")) {
                File f = new File(cp);
                if (f.exists()) return Uri.fromFile(f); // file:///data/user/...
            }
            return Uri.parse(cp);
        }
        // Fallback: embedded MediaStore album art.
        // Nota: content://media/external/audio/albumart/<id> espera el ALBUM_ID,
        // no el _ID de la canción. Si la canción viene de MediaStore scan, el id
        // almacenado en Song es el _ID; en ese caso este fallback puede fallar
        // para algunas canciones. La portada siempre queda en customCoverPath
        // tras el escaneo (cacheEmbeddedCover), por lo que este path solo se
        // alcanza en casos excepcionales.
        return Uri.parse("content://media/external/audio/albumart/" + song.getId());
    }

    public void togglePlayPause() {
        if (controller == null) return;
        if (controller.isPlaying()) controller.pause();
        else controller.play();
    }

    public void playNext() {
        if (controller == null || queue.isEmpty()) return;
        if (controller.hasNextMediaItem()) controller.seekToNextMediaItem();
    }

    public void playPrevious() {
        if (controller == null || queue.isEmpty()) return;
        if (controller.getCurrentPosition() > 3000) controller.seekTo(0);
        else if (controller.hasPreviousMediaItem()) controller.seekToPreviousMediaItem();
    }

    /**
     * Igual que playPrevious() pero SIN el comportamiento de "reiniciar la
     * canción actual si ya lleva más de 3s de reproducción". Se usa desde el
     * gesto de swipe, donde el usuario ya eligió explícitamente ir a la
     * canción anterior (a diferencia del botón físico ⏮, que replica el
     * comportamiento estándar tipo Spotify).
     */
    public void playPreviousForced() {
        if (controller == null || queue.isEmpty()) return;
        if (controller.hasPreviousMediaItem()) controller.seekToPreviousMediaItem();
    }

    /**
     * La canción que sonará al pasar a la siguiente (para mostrar su carátula durante el gesto).
     * La resuelve el reproductor, así respeta Aleatorio y Repetir.
     */
    public Song peekNextSong() {
        if (controller == null) return null;
        return songAt(controller.getNextMediaItemIndex());
    }

    /** Ver peekNextSong(). Misma lógica pero hacia atrás. */
    public Song peekPreviousSong() {
        if (controller == null) return null;
        return songAt(controller.getPreviousMediaItemIndex());
    }

    private Song songAt(int index) {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    public void seekTo(long ms) {
        if (controller != null) controller.seekTo(ms);
    }

    public void setShuffleEnabled(boolean enabled) {
        if (controller == null) return;
        updateShuffle(enabled);
        controller.setShuffleModeEnabled(enabled);
        persistState();
    }

    public void setRepeatMode(@Player.RepeatMode int mode) {
        if (controller == null) return;
        updateRepeat(mode);
        controller.setRepeatMode(mode);
        persistState();
    }

    private void updateShuffle(boolean enabled) {
        shuffleOn = enabled;
        shuffleLive.setValue(enabled);
    }

    private void updateRepeat(int mode) {
        repeatMode = mode;
        repeatLive.setValue(mode);
    }

    public LiveData<Boolean> getShuffleLive() { return shuffleLive; }
    public LiveData<Integer> getRepeatLive()  { return repeatLive; }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public LiveData<Boolean>  getIsPlaying()       { return isPlaying; }
    public LiveData<Song>     getCurrentSong()      { return currentSong; }
    public LiveData<Integer>  getCurrentIndexLive() { return currentIndex; }
    public LiveData<List<Song>> getQueueLive()      { return queueLive; }

    public long    getDuration()       { return controller != null ? controller.getDuration() : 0L; }
    public long    getPositionMs()     { return controller != null ? controller.getCurrentPosition() : 0L; }
    public boolean isConnected()       { return controller != null && controller.isConnected(); }
    public boolean isPlaying()         { return controller != null && controller.isPlaying(); }
    public boolean isShuffleOn()       { return shuffleOn; }
    public int     getRepeatMode()     { return repeatMode; }
    public Song    getCurrentSongValue() { return currentSong.getValue(); }
    public int     getCurrentQueueIndex() { return queueIndex; }
    public List<Song> getQueue()       { return queue; }
}
