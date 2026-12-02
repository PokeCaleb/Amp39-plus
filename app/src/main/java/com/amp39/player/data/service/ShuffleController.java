package com.amp39.player.data.service;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ShuffleOrder;

import com.amp39.player.utils.ShuffleSequence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Controla el orden aleatorio del reproductor. El orden que trae ExoPlayer es totalmente al
 * azar: la canción actual puede quedar a la mitad o al final y la música se detiene sin haber
 * sonado toda la lista. Aquí la actual queda primera y las ediciones de la cola respetan el orden.
 */
@UnstableApi
final class ShuffleController implements Player.Listener {

    private final ExoPlayer player;
    private final Random random = new Random();
    /** Identificadores internos de la cola: si todos cambian, es una cola nueva. */
    private Set<Object> knownUids = new HashSet<>();
    /** Ids de las canciones en el orden aleatorio vigente. */
    private List<String> order = new ArrayList<>();

    ShuffleController(ExoPlayer player) { this.player = player; }

    @Override
    public void onShuffleModeEnabledChanged(boolean enabled) {
        if (enabled) apply(ShuffleSequence.startingAt(
                player.getMediaItemCount(), player.getCurrentMediaItemIndex(), random));
    }

    @Override
    public void onTimelineChanged(@NonNull Timeline ignored, int reason) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return;
        Timeline timeline = player.getCurrentTimeline();
        Set<Object> uids = new HashSet<>();
        Timeline.Window window = new Timeline.Window();
        boolean sameQueue = false;
        for (int i = 0; i < timeline.getWindowCount(); i++) {
            Object uid = timeline.getWindow(i, window).uid;
            uids.add(uid);
            if (knownUids.contains(uid)) sameQueue = true;
        }
        boolean changed = !uids.equals(knownUids);
        boolean moved = !changed && !queueOrder(timeline).equals(order);
        knownUids = uids;
        if (!player.getShuffleModeEnabled() || timeline.isEmpty()) {
            order = queueOrder(timeline);
        } else if (!sameQueue) {
            apply(ShuffleSequence.startingAt(
                    timeline.getWindowCount(), player.getCurrentMediaItemIndex(), random));
        } else if (changed || moved) {
            apply(ShuffleSequence.afterEdit(
                    order, mediaIds(), player.getCurrentMediaItemIndex(), random));
        }
    }

    private void apply(int[] sequence) {
        if (sequence.length == 0 || sequence.length != player.getMediaItemCount()) return;
        List<String> ids = mediaIds();
        List<String> next = new ArrayList<>(sequence.length);
        for (int index : sequence) next.add(ids.get(index));
        // Se guarda antes: setShuffleOrder vuelve a avisar y así no hay nada más que cambiar.
        order = next;
        player.setShuffleOrder(
                new ShuffleOrder.DefaultShuffleOrder(sequence, random.nextLong()));
    }

    private List<String> mediaIds() {
        List<String> ids = new ArrayList<>(player.getMediaItemCount());
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            ids.add(player.getMediaItemAt(i).mediaId);
        }
        return ids;
    }

    /** Ids siguiendo el orden aleatorio que tiene ahora la cola. */
    private List<String> queueOrder(Timeline timeline) {
        List<String> ids = new ArrayList<>(timeline.getWindowCount());
        Timeline.Window window = new Timeline.Window();
        for (int i = timeline.getFirstWindowIndex(true); i != C.INDEX_UNSET;
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)) {
            ids.add(timeline.getWindow(i, window).mediaItem.mediaId);
        }
        return ids;
    }
}
