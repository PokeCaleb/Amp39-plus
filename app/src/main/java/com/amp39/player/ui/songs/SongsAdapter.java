package com.amp39.player.ui.songs;

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.databinding.ItemSongBinding;
import com.amp39.player.utils.CoverSignatureManager;
import java.io.File;
import java.util.List;

public class SongsAdapter extends ListAdapter<Song, SongsAdapter.SongViewHolder> {

    public interface OnSongClickListener {
        void onSongClick(Song song, int position);
        void onMoreClick(Song song, int position);
    }

    public interface OnFavoriteClickListener {
        // isFavorite is the NEW desired state (already determined by the adapter)
        void onFavoriteClick(Song song, boolean newFavoriteState);
    }

    public interface OnDragStartListener {
        void onDragStart(RecyclerView.ViewHolder holder);
    }

    private final OnSongClickListener listener;
    private OnFavoriteClickListener favoriteListener;
    private OnDragStartListener dragStartListener;
    private long currentlyPlayingId = -1;
    private boolean showDragHandles = false;

    public SongsAdapter(OnSongClickListener listener) {
        super(DIFF);
        this.listener = listener;
    }

    public void setFavoriteListener(OnFavoriteClickListener l) { this.favoriteListener = l; }
    public void setDragStartListener(OnDragStartListener l) { this.dragStartListener = l; }

    public void setShowDragHandles(boolean show) {
        this.showDragHandles = show;
        // Usar payload "drag" para actualizar solo la visibilidad del handle
        // sin recargar la portada de cada item (que causaba el parpadeo).
        int size = getCurrentList().size();
        if (size > 0) notifyItemRangeChanged(0, size, "drag");
    }

    public void setCurrentlyPlayingId(long newId) {
        long oldId = currentlyPlayingId;
        currentlyPlayingId = newId;
        List<Song> list = getCurrentList();
        for (int i = 0; i < list.size(); i++) {
            long itemId = list.get(i).getId();
            if (itemId == oldId || itemId == newId) notifyItemChanged(i, "highlight");
        }
    }

    /** Forces a cache-busted Glide reload for this song in the list. */
    public void invalidateCover(Context ctx, long songId) {
        CoverSignatureManager.getInstance(ctx).invalidateSong(songId);
        notifyCoverChanged(songId);
    }

    /**
     * Solo refresca la fila en pantalla (sin volver a invalidar la firma).
     * Se usa cuando OTRA pantalla ya invalidó la firma y solo queremos que
     * esta lista se entere y recargue esa fila — llamar a invalidateCover()
     * aquí de nuevo re-emitiría el evento global y causaría un bucle.
     */
    public void notifyCoverChanged(long songId) {
        List<Song> list = getCurrentList();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId() == songId) {
                notifyItemChanged(i, "cover");
                break;
            }
        }
    }

    private static final DiffUtil.ItemCallback<Song> DIFF = new DiffUtil.ItemCallback<Song>() {
        @Override
        public boolean areItemsTheSame(@NonNull Song a, @NonNull Song b) {
            return a.getId() == b.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull Song a, @NonNull Song b) {
            boolean coversMatch = (a.getCustomCoverPath() == null && b.getCustomCoverPath() == null)
                    || (a.getCustomCoverPath() != null
                    && a.getCustomCoverPath().equals(b.getCustomCoverPath()));
            boolean titleMatch = a.getDisplayTitle().equals(b.getDisplayTitle());
            return titleMatch
                    && a.getArtist().equals(b.getArtist())
                    && coversMatch
                    && a.getDuration() == b.getDuration()
                    && a.isFavorite() == b.isFavorite();
        }
    };

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView rv) {
        super.onAttachedToRecyclerView(rv);
        // Sin la animación de "cambio", un favorito o un cambio de canción no crea una fila nueva
        // (que cargaba la carátula desde cero y la hacía desaparecer un instante).
        RecyclerView.ItemAnimator a = rv.getItemAnimator();
        if (a instanceof androidx.recyclerview.widget.SimpleItemAnimator)
            ((androidx.recyclerview.widget.SimpleItemAnimator) a).setSupportsChangeAnimations(false);
    }

    @Override
    public void onViewRecycled(@NonNull SongViewHolder holder) {
        super.onViewRecycled(holder);
        // Limpiar tag y cancelar carga Glide al reciclar el holder.
        // Sin esto, el tag del holder anterior persiste y puede hacer que
        // la comparación de customCoverPath devuelva un falso-igual,
        // mostrando la portada equivocada sin parpadeo visible pero con
        // imagen incorrecta, o un falso-diferente causando recargas innecesarias.
        holder.b.ivSongCover.setTag(null);
        com.amp39.player.ui.common.CoverLoader.clear(holder.b.ivSongCover);
    }

    @NonNull
    @Override
    public SongViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new SongViewHolder(ItemSongBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull SongViewHolder holder, int position) {
        holder.bind(getItem(position), currentlyPlayingId);
    }

    @Override
    public void onBindViewHolder(@NonNull SongViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            Song song = getItem(position);
            for (Object payload : payloads) {
                if ("highlight".equals(payload)) {
                    holder.updateHighlight(song, currentlyPlayingId);
                } else if ("cover".equals(payload)) {
                    holder.loadCover(holder.b.getRoot().getContext(), song);
                } else if ("drag".equals(payload)) {
                    // Solo actualizar visibilidad del handle, sin tocar la portada
                    holder.updateDragHandle(showDragHandles);
                }
            }
        } else {
            onBindViewHolder(holder, position);
        }
    }

    class SongViewHolder extends RecyclerView.ViewHolder {
        final ItemSongBinding b;

        SongViewHolder(ItemSongBinding binding) {
            super(binding.getRoot());
            b = binding;
        }

        void bind(Song song, long playingId) {
            b.tvSongTitle.setText(song.getDisplayTitle());
            b.tvSongArtist.setText(song.getArtist());
            String duration = com.amp39.player.ui.songs.SongsAdapter.formatDuration(song.getDuration());
            b.tvSongDuration.setText(duration);
            b.tvSongDuration.setVisibility(duration.isEmpty() ? View.GONE : View.VISIBLE);
            updateHighlight(song, playingId);
            updateDragHandle(showDragHandles);
            updateFavoriteIcon(song.isFavorite());

            // CoverLoader reconoce si la fila ya muestra esa carátula y en ese caso no la recarga.
            loadCover(b.getRoot().getContext(), song);

            b.btnFavorite.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                Song s = getItem(pos);

                // Determine the new state we want
                boolean newState = !s.isFavorite();

                // Update icon immediately without touching the immutable list
                updateFavoriteIcon(newState);

                // Tell the listener the new desired state
                if (favoriteListener != null) favoriteListener.onFavoriteClick(s, newState);
            });

            if (showDragHandles) {
                b.ivDragHandle.setVisibility(View.VISIBLE);
                b.ivDragHandle.setOnTouchListener((v, event) -> {
                    if (event.getAction() == MotionEvent.ACTION_DOWN) {
                        if (dragStartListener != null) dragStartListener.onDragStart(this);
                        return true;
                    }
                    return false;
                });
            } else {
                b.ivDragHandle.setVisibility(View.GONE);
                b.ivDragHandle.setOnTouchListener(null);
            }

            b.getRoot().setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (listener != null && pos != RecyclerView.NO_POSITION)
                    listener.onSongClick(song, pos);
            });
            b.btnMore.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (listener != null && pos != RecyclerView.NO_POSITION)
                    listener.onMoreClick(song, pos);
            });
        }

        void updateDragHandle(boolean show) {
            if (b.ivDragHandle != null) {
                b.ivDragHandle.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        }

        void updateHighlight(Song song, long playingId) {
            boolean playing = song.getId() == playingId && playingId != -1;
            b.getRoot().setActivated(playing);
            com.amp39.player.ui.theme.DynamicTheme.refresh(b.getRoot());
        }

        void updateFavoriteIcon(boolean isFavorite) {
            b.btnFavorite.setImageResource(
                isFavorite ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
        }

        void loadCover(Context ctx, Song song) {
            com.amp39.player.ui.common.CoverLoader.load(b.ivSongCover, song);
        }
    }

    // ── Static helpers ────────────────────────────────────────────────────────

    /** "4:44" o "1:02:03"; vacío si no se conoce la duración. */
    public static String formatDuration(long millis) {
        if (millis <= 0) return "";
        long total = millis / 1000;
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long seconds = total % 60;
        return hours > 0
                ? String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(java.util.Locale.US, "%d:%02d", minutes, seconds);
    }

    public static Object resolveCoverSource(Song song) {
        String cp = song.getCustomCoverPath();
        if (cp != null && !cp.isEmpty()) {
            if (cp.startsWith("/")) {
                File f = new File(cp);
                if (f.exists()) return f;
            }
            return Uri.parse(cp);
        }
        return Uri.parse("content://media/external/audio/albumart/" + song.getId());
    }
}
