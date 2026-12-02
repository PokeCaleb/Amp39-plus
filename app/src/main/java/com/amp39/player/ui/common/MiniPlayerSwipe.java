package com.amp39.player.ui.common;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.amp39.player.data.model.Song;
import com.amp39.player.utils.PlayerManager;

/**
 * Gesto del mini player como un scroll vertical normal: al arrastrar hacia arriba aparece la
 * canción siguiente entrando desde abajo, y hacia abajo la anterior entrando desde arriba.
 * Al soltar pasa a ella (si se arrastró lo suficiente o con un empujón) o vuelve con rebote.
 * Un toque sin arrastre abre el reproductor mediante {@code onOpen}.
 */
public final class MiniPlayerSwipe {

    private MiniPlayerSwipe() {}

    /** Panel con la carátula y los textos de la canción vecina, que acompaña al contenido real. */
    private static final class Ghost {
        FrameLayout layer;     // cubre toda la tarjeta; deja pasar los toques a los botones
        FrameLayout pane;      // con fondo, solo sobre la zona de carátula + textos
        ImageView cover;
        TextView title, artist;
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attach(View card, Runnable onOpen, ImageView realCover,
                              TextView realTitle, TextView realArtist) {
        final View column = (View) realTitle.getParent();
        final View[] content = {realCover, column};
        final ViewConfiguration vc = ViewConfiguration.get(card.getContext());
        final int slop = vc.getScaledTouchSlop();
        final int minFling = vc.getScaledMinimumFlingVelocity();
        final float[] down = new float[2];
        final boolean[] dragging = {false};
        final boolean[] busy = {false};
        final boolean[] passed = {false};
        final int[] dir = {0};                    // -1 arriba (siguiente), +1 abajo (anterior)
        final Song[] target = {null};
        final Ghost[] ghost = {null};
        final VelocityTracker[] tracker = {null};

        card.setOnTouchListener((v, e) -> {
            final float h = Math.max(1f, v.getHeight());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    dragging[0] = false;
                    passed[0] = false;
                    dir[0] = 0;
                    if (tracker[0] != null) tracker[0].recycle();
                    tracker[0] = VelocityTracker.obtain();
                    tracker[0].addMovement(e);
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    if (tracker[0] != null) tracker[0].addMovement(e);
                    if (busy[0]) return true;
                    float dy = e.getRawY() - down[1];
                    float dx = e.getRawX() - down[0];
                    if (!dragging[0] && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) {
                        dragging[0] = true;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (!dragging[0]) return true;

                    int d = dy < 0 ? -1 : 1;
                    if (d != dir[0]) {   // cambió de sentido: se muestra la otra vecina
                        dir[0] = d;
                        PlayerManager pm = PlayerManager.getInstance();
                        target[0] = d < 0 ? pm.peekNextSong() : pm.peekPreviousSong();
                        ghost[0] = prepareGhost(card, ghost[0], target[0], realCover, realTitle,
                                realArtist, column);
                    }
                    boolean hasTarget = target[0] != null;
                    // Con canción vecina sigue al dedo 1:1; sin ella, con mucha resistencia.
                    float move = hasTarget ? Math.max(-h, Math.min(h, dy))
                            : (float) (Math.signum(dy) * h * 0.25f * (1 - Math.exp(-Math.abs(dy) / h)));
                    place(content, ghost[0], move, h, d, hasTarget);
                    boolean over = hasTarget && Math.abs(dy) > h * 0.3f;
                    if (over && !passed[0]) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    passed[0] = over;
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float dy = e.getRawY() - down[1];
                    float vy = 0f;
                    if (tracker[0] != null) {
                        tracker[0].addMovement(e);
                        tracker[0].computeCurrentVelocity(1000);
                        vy = tracker[0].getYVelocity();
                        tracker[0].recycle();
                        tracker[0] = null;
                    }
                    boolean cancelled = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                    if (busy[0]) return true;
                    if (!dragging[0]) {
                        if (!cancelled && onOpen != null) {
                            v.performClick();
                            onOpen.run();
                        }
                        return true;
                    }
                    dragging[0] = false;
                    boolean fling = Math.abs(vy) > minFling * 8 && Math.signum(vy) == Math.signum(dy);
                    boolean commit = !cancelled && target[0] != null
                            && (Math.abs(dy) > h * 0.3f || fling);
                    final int d = dir[0];
                    final Ghost g = ghost[0];
                    final Song wanted = target[0];

                    if (!commit) {
                        // Vuelve con un pequeño rebote y la vecina se retira.
                        animate(content, g, 0f, h, d, target[0] != null, 240,
                                new OvershootInterpolator(1.6f), () -> hideGhost(g));
                        return true;
                    }
                    busy[0] = true;
                    // Termina el recorrido: la actual sale y la vecina queda en su lugar.
                    animate(content, g, d < 0 ? -h : h, h, d, true, 200,
                            new DecelerateInterpolator(1.4f), () -> {
                        PlayerManager pm = PlayerManager.getInstance();
                        if (d < 0) pm.playNext(); else pm.playPreviousForced();
                        // El contenido real vuelve a su sitio por detrás; la vecina sigue
                        // tapándolo hasta que el reproductor confirma el cambio.
                        for (View c : content) c.setTranslationY(0f);
                        waitForSong(v, pm, wanted, g, () -> busy[0] = false);
                    });
                    return true;
                }
                default:
                    return true;
            }
        });
    }

    /** Oculta la vecina cuando el reproductor ya muestra la canción esperada (máx. ~0,7 s). */
    private static void waitForSong(View card, PlayerManager pm, Song wanted, Ghost g, Runnable done) {
        final long start = System.currentTimeMillis();
        card.post(new Runnable() {
            @Override public void run() {
                Song cur = pm.getCurrentSongValue();
                boolean ready = wanted == null || (cur != null && cur.getId() == wanted.getId());
                if (ready || System.currentTimeMillis() - start > 700) {
                    // Pequeño margen para que la carátula real termine de cargar.
                    card.postDelayed(() -> { hideGhost(g); done.run(); }, 90);
                } else {
                    card.postDelayed(this, 30);
                }
            }
        });
    }

    // ── Panel de la canción vecina ────────────────────────────────────────────

    private static Ghost prepareGhost(View card, Ghost g, Song song, ImageView realCover,
                                      TextView realTitle, TextView realArtist, View column) {
        if (g == null) {
            g = new Ghost();
            Ghost n = g;
            n.layer = new FrameLayout(card.getContext());
            n.pane = new FrameLayout(card.getContext());
            n.cover = new ImageView(card.getContext());
            n.title = new TextView(card.getContext());
            n.artist = new TextView(card.getContext());
            n.layer.addView(n.pane);
            n.pane.addView(n.cover);
            n.pane.addView(n.title);
            n.pane.addView(n.artist);
            ((ViewGroup) card).addView(n.layer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (song == null) { g.layer.setVisibility(View.GONE); return g; }

        // Se copian posición, tamaño y estilo de las vistas reales.
        int[] c = new int[2], r = new int[2];
        card.getLocationOnScreen(c);
        realCover.getLocationOnScreen(r);
        int paneLeft = r[0] - c[0];
        column.getLocationOnScreen(r);
        int colLeft = r[0] - c[0], colTop = r[1] - c[1];
        int paneW = colLeft + column.getWidth() - paneLeft;

        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(paneW, card.getHeight());
        pp.leftMargin = paneLeft;
        g.pane.setLayoutParams(pp);
        g.pane.setBackgroundColor(cardColor(card));

        realCover.getLocationOnScreen(r);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                realCover.getWidth(), realCover.getHeight());
        cp.leftMargin = r[0] - c[0] - paneLeft;
        cp.topMargin = r[1] - c[1];
        g.cover.setLayoutParams(cp);
        g.cover.setScaleType(realCover.getScaleType());

        style(g.title, realTitle, column, colLeft - paneLeft, realTitle, c);
        style(g.artist, realArtist, column, colLeft - paneLeft, realArtist, c);
        g.title.setText(song.getDisplayTitle());
        g.artist.setText(song.getArtist());
        CoverLoader.load(g.cover, song);

        g.layer.setVisibility(View.VISIBLE);
        return g;
    }

    private static void style(TextView t, TextView real, View column, int left, View anchor, int[] cardPos) {
        int[] r = new int[2];
        real.getLocationOnScreen(r);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(column.getWidth(), real.getHeight());
        lp.leftMargin = left;
        lp.topMargin = r[1] - cardPos[1];
        t.setLayoutParams(lp);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, real.getTextSize());
        t.setTypeface(real.getTypeface());
        t.setTextColor(real.getCurrentTextColor());
        t.setMaxLines(1);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(real.getGravity());
        t.setIncludeFontPadding(real.getIncludeFontPadding());
    }

    private static int cardColor(View card) {
        if (card instanceof com.google.android.material.card.MaterialCardView) {
            return ((com.google.android.material.card.MaterialCardView) card)
                    .getCardBackgroundColor().getDefaultColor();
        }
        return Color.TRANSPARENT;
    }

    private static void hideGhost(Ghost g) {
        if (g == null) return;
        g.layer.setVisibility(View.GONE);
        g.pane.setTranslationY(0f);
        CoverLoader.clear(g.cover);
    }

    // ── Movimiento ────────────────────────────────────────────────────────────

    /** {@code move}: desplazamiento del contenido real; la vecina va una altura detrás. */
    private static void place(View[] content, Ghost g, float move, float h, int dir, boolean ghostOn) {
        for (View c : content) c.setTranslationY(move);
        if (g != null && ghostOn) g.pane.setTranslationY(move + (dir < 0 ? h : -h));
    }

    private static void animate(View[] content, Ghost g, float move, float h, int dir,
                                boolean ghostOn, long ms,
                                android.animation.TimeInterpolator interp, Runnable end) {
        for (int i = 0; i < content.length; i++) {
            android.view.ViewPropertyAnimator a = content[i].animate()
                    .translationY(move).setDuration(ms).setInterpolator(interp);
            if (i == content.length - 1 && !(g != null && ghostOn)) a.withEndAction(end);
        }
        if (g != null && ghostOn) {
            g.pane.animate().translationY(move + (dir < 0 ? h : -h)).setDuration(ms)
                    .setInterpolator(interp).withEndAction(end);
        }
    }
}
