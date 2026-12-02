package com.amp39.player.ui.queue;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import java.util.ArrayList;
import java.util.List;

/** Lista de la cola de reproducción: tocar = reproducir, arrastrar = reordenar, quitar. */
class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.VH> {

    interface Listener {
        void onPlay(int position);
        void onRemove(int position);
        void onStartDrag(RecyclerView.ViewHolder holder);
    }

    private final List<Song> items = new ArrayList<>();
    private long currentSongId = -1L;
    private final Listener listener;

    QueueAdapter(Listener listener) {
        this.listener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    void setItems(List<Song> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }

    @SuppressLint("NotifyDataSetChanged")
    void setCurrentSongId(long id) {
        if (id == currentSongId) return;
        currentSongId = id;
        notifyDataSetChanged();
    }

    /** Mueve visualmente un elemento mientras se arrastra (el cambio real se guarda al soltar). */
    void move(int from, int to) {
        if (from < 0 || to < 0 || from >= items.size() || to >= items.size()) return;
        items.add(to, items.remove(from));
        notifyItemMoved(from, to);
    }

    void removeLocal(int position) {
        if (position < 0 || position >= items.size()) return;
        items.remove(position);
        notifyItemRemoved(position);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_queue, parent, false);
        return new VH(v);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Song song = items.get(position);
        h.title.setText(song.getDisplayTitle());
        h.artist.setText(song.getArtist());

        h.itemView.setActivated(song.getId() == currentSongId);
        com.amp39.player.ui.theme.DynamicTheme.refresh(h.itemView);

        h.itemView.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onPlay(pos);
        });
        h.remove.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onRemove(pos);
        });
        h.drag.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) listener.onStartDrag(h);
            return false;
        });
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView drag;
        final TextView title;
        final TextView artist;
        final ImageButton remove;

        VH(@NonNull View v) {
            super(v);
            drag = v.findViewById(R.id.queue_drag);
            title = v.findViewById(R.id.queue_item_title);
            artist = v.findViewById(R.id.queue_item_artist);
            remove = v.findViewById(R.id.queue_remove);
        }
    }
}
