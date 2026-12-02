package com.amp39.player.ui.player;

import android.content.Intent;
import androidx.core.content.ContextCompat;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.amp39.player.ui.common.BaseActivity;
import androidx.media3.common.Player;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import com.amp39.player.databinding.ActivityPlayerBinding;
import com.amp39.player.ui.playlists.AddToPlaylistBottomSheet;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.ViewAnimUtils;

public class PlayerActivity extends BaseActivity {
    private final com.amp39.player.utils.MediaStoreRequests mediaRequests =
            new com.amp39.player.utils.MediaStoreRequests(this);


    private ActivityPlayerBinding binding;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private boolean isSeeking = false;
    private android.widget.Toast modeToast;
    private Song currentSong;
    // Canción para la que se abrió el selector de carátula (la actual puede cambiar entretanto).
    private static final String STATE_COVER_SONG = "pending_cover_song";
    private long pendingCoverSongId = -1L;
    private MusicRepository repository;

    // ── Swipe vertical estilo reels (siguiente/anterior canción) ───────────
    // Ver campos e implementación completa junto a setupSwipeGesture() más abajo.
    private boolean isSwipeAnimating = false;

    // FIX: sustituye el delay hardcodeado de 800ms.
    // El repositorio llama a este callback cuando la copia del archivo termina.
    private final MusicRepository.CoverUpdateCallback coverUpdateCallback =
            new MusicRepository.CoverUpdateCallback() {
                @Override
                public void onCoverReady(long songId, String localPath) {
                    runOnUiThread(() -> {
                        if (binding == null || currentSong == null || currentSong.getId() != songId) {
                            // Ya suena otra canción (o se cerró la pantalla): actualizar solo
                            // la canción editada en la cola y avisar a las listas.
                            PlayerManager pm = PlayerManager.getInstance();
                            for (Song s : pm.getQueue()) {
                                if (s.getId() == songId) {
                                    s.setCustomCoverPath(localPath);
                                    pm.updateCurrentSongCover(s);
                                    break;
                                }
                            }
                            com.amp39.player.utils.CoverSignatureManager
                                    .getInstance(getApplicationContext()).invalidateSong(songId);
                            return;
                        }
                        currentSong.setCustomCoverPath(localPath);
                        loadAlbumArt(currentSong);
                        PlayerManager.getInstance().updateCurrentSongCover(currentSong);
                        // FIX: avisar a TODAS las pantallas (listas de canciones, favoritos,
                        // detalle de playlist) de que esta carátula cambió. Sin esto, el
                        // cambio se veía en el reproductor y en el mini-player, pero las
                        // listas seguían mostrando la carátula vieja hasta reabrir la app,
                        // porque su caché de Glide nunca se invalidaba.
                        com.amp39.player.utils.CoverSignatureManager.getInstance(PlayerActivity.this)
                                .invalidateSong(songId);
                    });
                }
            };

    private final ActivityResultLauncher<String> coverPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                final long songId = pendingCoverSongId;
                pendingCoverSongId = -1L;
                if (uri == null || songId == -1L) return;
                try {
                    getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {}
                applyPickedCover(songId, uri);
            });

    /** Aplica la imagen elegida a la canción para la que se abrió el selector. */
    private void applyPickedCover(long songId, Uri uri) {
        MusicRepository.getInstance(this).getSongByIdAsync(songId, target -> {
            if (target == null || isFinishing() || isDestroyed()) return;

            // 1. Vista previa inmediata, solo si esa canción sigue en pantalla.
            if (currentSong != null && currentSong.getId() == songId) {
                currentSong.setCustomCoverPath(uri.toString());
                loadAlbumArt(currentSong);
            }

            // 2. Preguntar si además debe escribirse en el archivo original
            //    (se salta automáticamente para .opus).
            com.amp39.player.utils.CoverWriteConfirm.ask(this, mediaRequests, target, writeToFile -> {
                // 3. Copia asíncrona + actualización de la base.
                repository.updateSongCover(target, uri.toString(), writeToFile, coverUpdateCallback);
            });
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_COVER_SONG, pendingCoverSongId);
    }

    @Override
    protected boolean usesDynamicColors() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingCoverSongId = savedInstanceState.getLong(STATE_COVER_SONG, -1L);
        }
        binding = ActivityPlayerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repository = MusicRepository.getInstance(this);

        // FIX: onBackPressed() deprecado → usar OnBackPressedCallback
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
                com.amp39.player.utils.ActivityTransitions.back(PlayerActivity.this);
            }
        });

        binding.toolbar.setNavigationOnClickListener(v -> {
            finish();
            com.amp39.player.utils.ActivityTransitions.back(PlayerActivity.this);
        });

        setupControls();
        observePlayer();
        startProgressUpdater();
        setupMenu();
        setupSwipeGesture();

        // El texto en movimiento solo avanza si la vista está "seleccionada".
        binding.tvSongTitle.setSelected(true);
        binding.tvToolbarTitle.setSelected(true);

        binding.toolbar.setOverflowIcon(ContextCompat.getDrawable(this, R.drawable.ic_more_horiz));
        binding.btnSleepTimer.setOnClickListener(v ->
                com.amp39.player.ui.common.SleepTimerDialog.show(this));
        binding.btnQueue.setOnClickListener(v ->
                com.amp39.player.ui.queue.QueueBottomSheet.show(getSupportFragmentManager()));
    }

    /**
     * Swipe vertical tipo TikTok/Reels para cambiar de canción, con arrastre
     * interactivo: la carátula sigue al dedo en tiempo real y muestra una
     * vista previa (preload) de la carátula de la canción siguiente/anterior
     * ANTES de confirmar el cambio. Si el usuario suelta sin cruzar el
     * umbral, todo vuelve a su lugar (spring-back) y no cambia la canción.
     *
     * - Deslizar hacia ARRIBA  → siguiente canción
     * - Deslizar hacia ABAJO   → canción anterior
     *
     * Se maneja manualmente en dispatchTouchEvent (no con GestureDetector.onFling,
     * que solo informa al soltar) para poder mover las vistas en cada
     * ACTION_MOVE. El gesto solo se activa si el toque inicial cae dentro de
     * la "zona de swipe" (entre el toolbar y el seekBar), así el Slider de
     * progreso y los botones de control siguen recibiendo sus eventos
     * normalmente, sin ningún conflicto.
     */
    private int touchSlopPx;
    private float dragStartX, dragStartY;
    private boolean touchStartedInSwipeZone = false;
    private boolean isDragging = false;
    private boolean dragIsNext = false;
    private float dragMaxDistance = 0f;
    private float lastDragProgress = 0f;

    private void setupSwipeGesture() {
        touchSlopPx = ViewConfiguration.get(this).getScaledTouchSlop();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        handleSwipeTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    private void handleSwipeTouch(MotionEvent ev) {
        if (binding == null || isSwipeAnimating) return;

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragStartX = ev.getRawX();
                dragStartY = ev.getRawY();
                isDragging = false;
                touchStartedInSwipeZone = isInSwipeZone(ev.getRawY());
                break;

            case MotionEvent.ACTION_MOVE:
                if (!touchStartedInSwipeZone) return;
                float dx = ev.getRawX() - dragStartX;
                float dy = ev.getRawY() - dragStartY;

                if (!isDragging) {
                    if (Math.abs(dy) > touchSlopPx && Math.abs(dy) > Math.abs(dx)) {
                        boolean wantNext = dy < 0;
                        PlayerManager pm = PlayerManager.getInstance();
                        Song preview = wantNext ? pm.peekNextSong() : pm.peekPreviousSong();
                        if (preview == null) return; // no hay a dónde ir (fin de la cola)
                        isDragging = true;
                        dragIsNext = wantNext;
                        beginDrag(preview);
                    }
                } else {
                    updateDragProgress(dy);
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (isDragging) {
                    isDragging = false;
                    endDrag();
                }
                touchStartedInSwipeZone = false;
                break;
        }
    }

    /** true si el toque cae entre el toolbar y el seekBar (la "tarjeta" de la canción). */
    private boolean isInSwipeZone(float rawY) {
        int[] topLoc = new int[2];
        binding.toolbar.getLocationOnScreen(topLoc);
        float zoneTop = topLoc[1] + binding.toolbar.getHeight();

        int[] bottomLoc = new int[2];
        binding.seekBar.getLocationOnScreen(bottomLoc);
        float zoneBottom = bottomLoc[1];

        return rawY >= zoneTop && rawY <= zoneBottom;
    }

    private void beginDrag(Song previewSong) {
        // Usamos la altura de TODO el bloque (carátula + título + artista), no solo
        // la carátula, para que la vista previa entrante siempre quede justo detrás
        // del borde del bloque saliente, sin sobreponerse al título/artista.
        dragMaxDistance = computeBlockHeight();
        lastDragProgress = 0f;

        float startTranslation = dragIsNext ? dragMaxDistance : -dragMaxDistance;
        binding.ivAlbumArtPreview.animate().cancel();
        binding.ivAlbumArtPreview.setTranslationY(startTranslation);
        binding.ivAlbumArtPreview.setAlpha(0.15f);
        binding.ivAlbumArtPreview.setVisibility(View.VISIBLE);
        binding.ivAlbumArtPreview.setImageResource(R.drawable.ic_default_album_art);

        Object src = com.amp39.player.ui.songs.SongsAdapter.resolveCoverSource(previewSong);
        Glide.with(this).clear(binding.ivAlbumArtPreview);
        fitArtRatio(binding.ivAlbumArtPreview, 1, 1);
        Glide.with(this).asBitmap().load(src)
                .signature(com.amp39.player.utils.CoverSignatureManager.getInstance(this)
                        .signatureFor(previewSong.getId()))
                .error(R.drawable.ic_default_album_art)
                .into(new com.bumptech.glide.request.target.BitmapImageViewTarget(binding.ivAlbumArtPreview) {
                    @Override
                    protected void setResource(Bitmap bmp) {
                        super.setResource(bmp);
                        if (bmp != null && binding != null) {
                            fitArtRatio(binding.ivAlbumArtPreview, bmp.getWidth(), bmp.getHeight());
                        }
                    }
                });
    }

    /** Distancia vertical entre el borde superior de la carátula y el borde inferior del artista. */
    private float computeBlockHeight() {
        int[] topLoc = new int[2];
        binding.ivAlbumArt.getLocationOnScreen(topLoc);
        int[] bottomLoc = new int[2];
        binding.tvArtist.getLocationOnScreen(bottomLoc);
        float height = (bottomLoc[1] + binding.tvArtist.getHeight()) - topLoc[1];
        return height > 0 ? height : 300f * getResources().getDisplayMetrics().density;
    }

    private void updateDragProgress(float dy) {
        // Solo se mueve en la dirección bloqueada al iniciar el gesto (0..dragMaxDistance)
        float progress = dragIsNext
                ? clamp(-dy, 0f, dragMaxDistance)
                : clamp(dy, 0f, dragMaxDistance);
        lastDragProgress = progress;
        float fraction = progress / dragMaxDistance;

        // El bloque completo (carátula + título + artista) se mueve como una sola unidad
        float signedCurrent = dragIsNext ? -progress : progress;
        binding.ivAlbumArt.setTranslationY(signedCurrent);
        binding.tvSongTitle.setTranslationY(signedCurrent);
        binding.tvArtist.setTranslationY(signedCurrent);

        // Desvanecimiento progresivo: la carátula actual se disuelve mientras
        // la carátula entrante aparece, como un cross-fade
        binding.ivAlbumArt.setAlpha(1f - fraction * 0.85f);
        binding.ivAlbumArtPreview.setAlpha(0.15f + fraction * 0.85f);

        // La preview viaja la misma distancia que el bloque, así su borde
        // siempre queda justo pegado al borde saliente del bloque, nunca lo cubre
        float previewTranslation = dragMaxDistance - progress;
        binding.ivAlbumArtPreview.setTranslationY(dragIsNext ? previewTranslation : -previewTranslation);
    }

    private float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private void endDrag() {
        boolean shouldCommit = lastDragProgress > dragMaxDistance * 0.32f;
        if (shouldCommit) commitDrag(); else cancelDrag();
    }

    /** El gesto cruzó el umbral: completa la transición y confirma el cambio de canción. */
    private void commitDrag() {
        isSwipeAnimating = true;
        float target = dragIsNext ? -dragMaxDistance : dragMaxDistance;

        binding.ivAlbumArt.animate().cancel();
        binding.ivAlbumArt.animate().translationY(target).alpha(0f).setDuration(140).start();
        binding.tvSongTitle.animate().cancel();
        binding.tvSongTitle.animate().translationY(target).alpha(0f).setDuration(140).start();
        binding.tvArtist.animate().cancel();
        binding.tvArtist.animate().translationY(target).alpha(0f).setDuration(140).start();

        binding.ivAlbumArtPreview.animate().cancel();
        binding.ivAlbumArtPreview.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(160)
                .withEndAction(() -> {
                    if (binding == null) return;
                    // Sella el swap visual: la preview (ya cargada) pasa a ser la carátula real,
                    // así no hay parpadeo mientras Glide recarga ivAlbumArt para la nueva canción.
                    binding.ivAlbumArt.setImageDrawable(binding.ivAlbumArtPreview.getDrawable());
                    android.graphics.drawable.Drawable art = binding.ivAlbumArt.getDrawable();
                    if (art != null) {
                        fitArtRatio(binding.ivAlbumArt, art.getIntrinsicWidth(), art.getIntrinsicHeight());
                    }
                    binding.ivAlbumArt.setTranslationY(0f);
                    binding.ivAlbumArt.setAlpha(1f);
                    binding.tvSongTitle.setTranslationY(0f);
                    binding.tvSongTitle.setAlpha(1f);
                    binding.tvArtist.setTranslationY(0f);
                    binding.tvArtist.setAlpha(1f);
                    binding.ivAlbumArtPreview.setVisibility(View.GONE);

                    PlayerManager pm = PlayerManager.getInstance();
                    if (dragIsNext) pm.playNext(); else pm.playPreviousForced();

                    isSwipeAnimating = false;
                })
                .start();
    }

    /** El gesto no cruzó el umbral: todo vuelve a su lugar, sin cambiar de canción. */
    private void cancelDrag() {
        isSwipeAnimating = true;

        binding.ivAlbumArt.animate().cancel();
        binding.ivAlbumArt.animate().translationY(0f).alpha(1f).setDuration(200).start();
        binding.tvSongTitle.animate().cancel();
        binding.tvSongTitle.animate().translationY(0f).alpha(1f).setDuration(200).start();
        binding.tvArtist.animate().cancel();
        binding.tvArtist.animate().translationY(0f).alpha(1f).setDuration(200).start();

        float offscreen = dragIsNext ? dragMaxDistance : -dragMaxDistance;
        binding.ivAlbumArtPreview.animate().cancel();
        binding.ivAlbumArtPreview.animate()
                .translationY(offscreen)
                .alpha(0.15f)
                .setDuration(200)
                .withEndAction(() -> {
                    if (binding == null) return;
                    binding.ivAlbumArtPreview.setVisibility(View.GONE);
                    isSwipeAnimating = false;
                })
                .start();
    }

    private void setupControls() {
        PlayerManager pm = PlayerManager.getInstance();

        binding.btnPlayPause.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.togglePlayPause(); });
        binding.btnNext.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playNext(); });
        binding.btnPrevious.setOnClickListener(v -> { ViewAnimUtils.pulse(v); pm.playPrevious(); });

        // El aspecto de estos botones lo actualiza observePlayer() con el estado real.
        binding.btnShuffle.setOnClickListener(v -> {
            if (!pm.isConnected()) return;
            ViewAnimUtils.pulse(v);
            boolean enabled = !pm.isShuffleOn();
            pm.setShuffleEnabled(enabled);
            showModeMessage(enabled ? R.string.shuffle_on : R.string.shuffle_off);
        });

        binding.btnRepeat.setOnClickListener(v -> {
            if (!pm.isConnected()) return;
            ViewAnimUtils.pulse(v);
            // Desactivado → toda la lista → solo esta canción → desactivado.
            int next = pm.getRepeatMode() == Player.REPEAT_MODE_OFF ? Player.REPEAT_MODE_ALL
                    : pm.getRepeatMode() == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE
                    : Player.REPEAT_MODE_OFF;
            pm.setRepeatMode(next);
            showModeMessage(repeatLabel(next));
        });

        binding.btnFavoritePlayer.setOnClickListener(v -> {
            ViewAnimUtils.pulse(v);
            if (currentSong != null) {
                boolean newState = !currentSong.isFavorite();
                currentSong.setFavorite(newState);
                updateFavoriteIcon();
                repository.setFavorite(currentSong, newState);
            }
        });

        binding.seekBar.setLabelFormatter(value -> fmt((long) (value * 1000f)));
        binding.seekBar.addOnSliderTouchListener(
                new com.google.android.material.slider.Slider.OnSliderTouchListener() {
                    public void onStartTrackingTouch(com.google.android.material.slider.Slider s) { isSeeking = true; }
                    public void onStopTrackingTouch(com.google.android.material.slider.Slider s) {
                        isSeeking = false;
                        pm.seekTo((long) (s.getValue() * 1000f));
                    }
                });

    }

    private void observePlayer() {
        PlayerManager pm = PlayerManager.getInstance();

        pm.getCurrentSong().observe(this, song -> {
            if (song == null) return;
            currentSong = song;
            binding.tvSongTitle.setText(song.getDisplayTitle());
            binding.tvToolbarTitle.setText(song.getDisplayTitle());
            binding.tvArtist.setText(song.getArtist());
            loadAlbumArt(song);
            updateFavoriteIcon();

            // FIX: observar SOLO la canción actual por ID en lugar de toda la lista.
            // Esto reemplaza el observeCoverUpdates() que iteraba O(n) songs en cada cambio.
            repository.getSongByIdLive(song.getId()).observe(this, updated -> {
                if (updated == null || currentSong == null
                        || updated.getId() != currentSong.getId()) return;

                // Sincronizar portada si cambió
                String newPath = updated.getCustomCoverPath();
                String oldPath = currentSong.getCustomCoverPath();
                boolean coverChanged = (newPath == null ? oldPath != null : !newPath.equals(oldPath));
                if (coverChanged) {
                    currentSong.setCustomCoverPath(newPath);
                    loadAlbumArt(currentSong);
                    PlayerManager.getInstance().updateCurrentSongCover(currentSong);
                }

                // Sincronizar favorito si lo cambió otra pantalla
                if (updated.isFavorite() != currentSong.isFavorite()) {
                    currentSong.setFavorite(updated.isFavorite());
                    updateFavoriteIcon();
                }
            });
        });

        // Si OTRA pantalla (lista de canciones, favoritos, playlist) cambia la carátula
        // de la canción que se está reproduciendo ahora mismo, refrescarla aquí también.
        com.amp39.player.utils.CoverSignatureManager.getInstance(this).getInvalidationEvent()
                .observe(this, songId -> {
                    if (songId != null && currentSong != null && currentSong.getId() == songId) {
                        loadAlbumArt(currentSong);
                    }
                });

        pm.getShuffleLive().observe(this, this::showShuffle);
        pm.getRepeatLive().observe(this, this::showRepeat);

        pm.getIsPlaying().observe(this, playing ->
                binding.btnPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play));
    }

    private void updateFavoriteIcon() {
        if (currentSong == null) return;
        binding.btnFavoritePlayer.setImageResource(
            currentSong.isFavorite() ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
    }

    private void loadAlbumArt(Song song) {
        // FIX parpadeo: NO limpiar/poner placeholder antes de cargar. Como aquí solo
        // hay UNA vista de carátula (no es un RecyclerView reciclando vistas), no hay
        // riesgo de mostrar la portada de otra canción por error — así que simplemente
        // dejamos la imagen anterior visible hasta que la nueva esté lista, y recién
        // ahí se reemplaza. Antes se hacía Glide.clear() + setImageResource(placeholder)
        // de forma inmediata Y ADEMÁS se forzaba skipMemoryCache/diskCacheStrategy(NONE),
        // obligando a una re-decodificación completa desde disco en CADA cambio de
        // canción: esos dos factores juntos causaban el parpadeo/desaparición reportada.
        //
        // Ahora se usa caché normal + firma de CoverSignatureManager (el mismo mecanismo
        // que ya usan las listas de canciones), que además hace que volver a mostrar una
        // carátula ya vista sea instantáneo, y se sigue invalidando correctamente cuando
        // el usuario cambia una carátula (ver coverUpdateCallback más arriba).
        Object src = com.amp39.player.ui.songs.SongsAdapter.resolveCoverSource(song);
        Glide.with(this).asBitmap().load(src)
                .signature(com.amp39.player.utils.CoverSignatureManager.getInstance(this)
                        .signatureFor(song.getId()))
                .error(R.drawable.ic_default_album_art)
                .into(new CustomTarget<Bitmap>() {
                    public void onResourceReady(Bitmap bmp, Transition<? super Bitmap> t) {
                        if (binding == null) return;
                        binding.ivAlbumArt.setImageBitmap(bmp);
                        fitArtRatio(binding.ivAlbumArt, bmp.getWidth(), bmp.getHeight());
                    }
                    public void onLoadCleared(android.graphics.drawable.Drawable p) {
                        if (binding == null) return;
                        binding.ivAlbumArt.setImageResource(R.drawable.ic_default_album_art);
                        fitArtRatio(binding.ivAlbumArt, 1, 1);
                    }
                    public void onLoadFailed(android.graphics.drawable.Drawable errorDrawable) {
                        if (binding == null) return;
                        binding.ivAlbumArt.setImageResource(R.drawable.ic_default_album_art);
                        fitArtRatio(binding.ivAlbumArt, 1, 1);
                    }
                });
    }

    /** Ajusta el marco a la proporción de la imagen, para que las esquinas redondeadas
     *  queden sobre la carátula misma (sea horizontal, vertical o cuadrada). */
    private void fitArtRatio(View art, int width, int height) {
        if (width <= 0 || height <= 0) return;
        androidx.constraintlayout.widget.ConstraintLayout.LayoutParams params =
                (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) art.getLayoutParams();
        String ratio = width + ":" + height;
        if (!ratio.equals(params.dimensionRatio)) {
            params.dimensionRatio = ratio;
            art.setLayoutParams(params);
        }
    }

    private void startProgressUpdater() {
        progressHandler.removeCallbacksAndMessages(null); // evita ciclos duplicados
        progressHandler.postDelayed(new Runnable() {
            public void run() {
                if (!isSeeking) updateProgress();
                progressHandler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void updateProgress() {
        PlayerManager pm = PlayerManager.getInstance();
        long pos = pm.getPositionMs();
        long dur = pm.getDuration();
        if (dur <= 0) return;

        // FIX: el Slider usaba una escala fija de 0 a 100 (porcentaje), por eso la
        // burbuja que Material Slider muestra al arrastrar mostraba "50" a mitad de
        // canción en vez de un tiempo real. Ahora el rango del Slider son los
        // segundos REALES de duración de la canción, y un LabelFormatter (ver
        // setupControls) convierte ese valor a "mm:ss" para la burbuja.
        float durSec = dur / 1000f;
        if (binding.seekBar.getValueTo() != durSec) {
            binding.seekBar.setValueTo(Math.max(durSec, 0.01f));
        }
        float posSec = Math.min(pos / 1000f, durSec);
        binding.seekBar.setValue(Math.max(posSec, 0f));

        binding.tvCurrentTime.setText(fmt(pos));
        binding.tvDuration.setText(fmt(dur));
    }

    private String fmt(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private void showShuffle(boolean enabled) {
        binding.btnShuffle.setContentDescription(
                getString(enabled ? R.string.shuffle_on : R.string.shuffle_off));
        showMode(binding.btnShuffle, enabled);
    }

    private void showRepeat(int mode) {
        binding.btnRepeat.setContentDescription(getString(repeatLabel(mode)));
        showMode(binding.btnRepeat, mode != Player.REPEAT_MODE_OFF);
        // El "1" distingue "repetir esta canción" de "repetir toda la lista".
        binding.tvRepeatOneBadge.setVisibility(
                mode == Player.REPEAT_MODE_ONE ? View.VISIBLE : View.GONE);
    }

    /** Activado: fondo resaltado e icono del color de acento. */
    private void showMode(View button, boolean active) {
        button.setActivated(active);
        com.amp39.player.ui.theme.DynamicTheme.refresh(button);
    }

    private static int repeatLabel(int mode) {
        if (mode == Player.REPEAT_MODE_ALL) return R.string.repeat_all;
        if (mode == Player.REPEAT_MODE_ONE) return R.string.repeat_one;
        return R.string.repeat_off;
    }

    private void showModeMessage(int text) {
        if (modeToast != null) modeToast.cancel();
        modeToast = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT);
        modeToast.show();
    }

    private void setupMenu() {
        binding.toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_change_cover) {
                if (currentSong != null) {
                    pendingCoverSongId = currentSong.getId();
                    coverPickerLauncher.launch("image/*");
                }
                return true;
            } else if (id == R.id.action_add_to_playlist) {
                if (currentSong != null)
                    AddToPlaylistBottomSheet.newInstance(currentSong).show(getSupportFragmentManager(), "add");
                return true;
            } else if (id == R.id.action_rename) {
                showRenameDialog(); return true;
            } else if (id == R.id.action_lyrics) {
                com.amp39.player.ui.lyrics.LyricsBottomSheet.show(getSupportFragmentManager());
                return true;
            }
            return false;
        });
    }

    private void showRenameDialog() {
        if (currentSong == null) return;
        com.amp39.player.ui.common.SongDialogs.showRename(this, currentSong, this::applyRename);
    }

    /** @param newName texto nuevo, o null para "Restablecer original". */
    private void applyRename(String newName) {
        final Song target = currentSong;
        if (target == null) return;
        com.amp39.player.utils.TitleWriteConfirm.ask(this, mediaRequests, target, writeToFile -> {
            if (binding == null || currentSong != target) return;
            repository.updateCustomTitle(target, newName, this, writeToFile,
                new com.amp39.player.utils.TagWriter.Result() {
                    public void onSuccess() { applyTitleToUi(target, newName, null); }
                    public void onError(String msg) {
                        applyTitleToUi(target, newName, (newName != null
                                ? "Nombre guardado" : "Nombre restablecido")
                                + " (no se pudo escribir en el archivo: " + msg + ")");
                    }
                });
        });
    }

    private void applyTitleToUi(Song target, String newName, String snackbarMessage) {
        if (binding == null || currentSong != target) return;
        currentSong.setCustomTitle(newName);
        binding.tvSongTitle.setText(currentSong.getDisplayTitle());
        binding.tvToolbarTitle.setText(currentSong.getDisplayTitle());
        if (snackbarMessage != null) {
            com.google.android.material.snackbar.Snackbar.make(binding.getRoot(),
                    snackbarMessage,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        startProgressUpdater();
    }

    @Override
    protected void onStop() {
        progressHandler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        progressHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
        binding = null;
    }
}
