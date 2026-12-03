package com.amp39.player.data.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import androidx.annotation.Nullable;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import com.amp39.player.audio.EqualizerAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.CommandButton;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionResult;
import com.amp39.player.R;
import android.app.PendingIntent;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

/**
 * Foreground service that holds the MediaSession and ExoPlayer instance.
 *
 * Notification artwork: Media3's DefaultMediaNotificationProvider reads
 * MediaMetadata.artworkUri. When the user sets a custom cover we update
 * the current MediaItem's metadata so the notification reflects it instantly.
 */
@UnstableApi
public class MusicService extends MediaSessionService {

    /**
     * Apaga la app por completo: detiene la música, quita la notificación y cierra el proceso.
     * Se puede pedir con un Intent a este servicio (botón de la app) o con el botón "Apagar"
     * de la notificación (comando personalizado de la sesión).
     */
    public static final String ACTION_SHUTDOWN = "com.amp39.player.action.SHUTDOWN";
    private static final SessionCommand SHUTDOWN_COMMAND =
            new SessionCommand(ACTION_SHUTDOWN, Bundle.EMPTY);
    /** Botón de corazón de la notificación: marca o quita de favoritos la canción actual. */
    public static final String ACTION_FAVORITE = "com.amp39.player.action.FAVORITE";
    private static final SessionCommand FAVORITE_COMMAND =
            new SessionCommand(ACTION_FAVORITE, Bundle.EMPTY);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long currentSongId = 0L;
    private boolean currentFavorite = false;
    private final FavoriteSync.Listener favoriteListener = (id, fav) -> mainHandler.post(() -> {
        if (id == currentSongId) { currentFavorite = fav; refreshCustomLayout(); }
    });

    private MediaSession mediaSession;
    private ExoPlayer player;
    private com.amp39.player.data.history.PlayTracker playTracker;

    @Override
    public void onCreate() {
        super.onCreate();

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        // FIX: los archivos .opus (contenedor Ogg) no traen una tabla de búsqueda
        // indexada como MP3/M4A — por defecto, ExoPlayer calcula su duración y
        // puntos de búsqueda mediante "bisección interpolada" (escaneando el
        // archivo), lo cual es notablemente más lento para preparar la pista que
        // formatos con índice. setConstantBitrateSeekingEnabled(true) habilita una
        // búsqueda aproximada asumiendo bitrate constante para los extractores que
        // lo soportan (incluido OggExtractor) — no viene activado por defecto.
        // La mayoría de los .opus están codificados a un bitrate objetivo estable,
        // así que esto debería acelerar notablemente el inicio de esas canciones
        // sin afectar a los demás formatos.
        androidx.media3.extractor.DefaultExtractorsFactory extractorsFactory =
                new androidx.media3.extractor.DefaultExtractorsFactory()
                        .setConstantBitrateSeekingEnabled(true);

        // Ecualizador propio: se inserta en la cadena de audio del reproductor.
        com.amp39.player.utils.EqualizerManager.getInstance().init(this);
        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                               boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new AudioProcessor[]{new EqualizerAudioProcessor()})
                        .build();
            }
        };

        player = new ExoPlayer.Builder(this, renderersFactory)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                        this, extractorsFactory))
                .build();

        // Historial para la sección Inicio.
        playTracker = new com.amp39.player.data.history.PlayTracker(this, player);
        player.addListener(playTracker);
        player.addListener(new ShuffleController(player));

        mediaSession = new MediaSession.Builder(this, player)
                .setId("Amp39Session")
                .setSessionActivity(openAppIntent())
                .setCustomLayout(buildCustomLayout())
                .setCallback(new MediaSession.Callback() {
                    /**
                     * El servicio está exportado (el sistema necesita controlar la sesión),
                     * así que cada controlador se valida: solo esta app y controladores de
                     * confianza del sistema (notificación, bloqueo, Bluetooth, etc.).
                     * Cualquier otra app es rechazada.
                     */
                    @Override
                    public MediaSession.ConnectionResult onConnect(
                            MediaSession session, MediaSession.ControllerInfo controller) {
                        if (MusicService.this.getPackageName().equals(controller.getPackageName())
                                || controller.isTrusted()) {
                            // Se habilita además el comando personalizado "Apagar".
                            return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                                    .setAvailableSessionCommands(
                                            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                                                    .buildUpon().add(SHUTDOWN_COMMAND)
                                                    .add(FAVORITE_COMMAND).build())
                                    .build();
                        }
                        return MediaSession.ConnectionResult.reject();
                    }

                    @Override
                    public ListenableFuture<SessionResult> onCustomCommand(
                            MediaSession session, MediaSession.ControllerInfo controller,
                            SessionCommand customCommand, Bundle args) {
                        if (ACTION_FAVORITE.equals(customCommand.customAction)) {
                            FavoriteSync.toggleAsync(MusicService.this, currentSongId);
                            return Futures.immediateFuture(
                                    new SessionResult(SessionResult.RESULT_SUCCESS));
                        }
                        if (ACTION_SHUTDOWN.equals(customCommand.customAction)) {
                            shutdown();
                            return Futures.immediateFuture(
                                    new SessionResult(SessionResult.RESULT_SUCCESS));
                        }
                        return Futures.immediateFuture(
                                new SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED));
                    }
                })
                .build();

        // El corazón de la notificación sigue a la canción actual y a los cambios de favorito.
        player.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
                trackCurrentItem(item);
            }
        });
        FavoriteSync.add(favoriteListener);
        trackCurrentItem(player.getCurrentMediaItem());

        // Use Media3's default provider — it reads artworkUri from MediaMetadata
        // and displays it as the notification large icon automatically.
        DefaultMediaNotificationProvider notifProvider =
                new DefaultMediaNotificationProvider.Builder(this)
                        .setNotificationId(1001)
                        .setChannelId("amp39_playback")
                        .setChannelName(R.string.app_name)
                        .build();
        notifProvider.setSmallIcon(R.drawable.ic_notification);
        setMediaNotificationProvider(notifProvider);
    }

    private PendingIntent openAppIntent() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch == null) launch = new Intent(this, com.amp39.player.ui.main.MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(this, 0, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private ImmutableList<CommandButton> buildCustomLayout() {
        CommandButton fav = new CommandButton.Builder()
                .setDisplayName(getString(currentFavorite
                        ? R.string.remove_from_favorites : R.string.add_to_favorites))
                .setIconResId(currentFavorite ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline)
                .setSessionCommand(FAVORITE_COMMAND)
                .build();
        // Botón "Apagar": es la forma de apagar la app cuando ya no está abierta.
        CommandButton shutdown = new CommandButton.Builder()
                .setDisplayName(getString(R.string.shutdown_action))
                .setIconResId(R.drawable.ic_power)
                .setSessionCommand(SHUTDOWN_COMMAND)
                .build();
        return ImmutableList.of(fav, shutdown);
    }

    private void refreshCustomLayout() {
        if (mediaSession != null) mediaSession.setCustomLayout(buildCustomLayout());
    }

    private void trackCurrentItem(@Nullable MediaItem item) {
        long id = 0L;
        try { if (item != null) id = Long.parseLong(item.mediaId); } catch (NumberFormatException ignored) {}
        currentSongId = id;
        currentFavorite = false;
        refreshCustomLayout();
        if (id > 0) {
            final long wanted = id;
            FavoriteSync.queryAsync(this, id, fav -> mainHandler.post(() -> {
                if (wanted == currentSongId && fav != currentFavorite) {
                    currentFavorite = fav;
                    refreshCustomLayout();
                }
            }));
        }
    }

    @Override
    public void onDestroy() {
        FavoriteSync.remove(favoriteListener);
        playTracker.release();
        mediaSession.release();
        player.release();
        super.onDestroy();
    }

    @Nullable
    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_SHUTDOWN.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        super.onStartCommand(intent, flags, startId);
        return START_STICKY;
    }

    private void shutdown() {
        try {
            player.stop();
            player.clearMediaItems();
        } catch (Exception ignored) {}
        stopForeground(Service.STOP_FOREGROUND_REMOVE);
        stopSelf();
        // Cierra el proceso un instante después (ya sin notificación ni reproducción), para
        // que la app quede realmente cerrada, incluidas las pantallas que siguieran abiertas.
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> Process.killProcess(Process.myPid()), 500);
    }
}
