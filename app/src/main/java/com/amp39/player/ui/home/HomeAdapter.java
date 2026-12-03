package com.amp39.player.ui.home;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.ui.common.CoverLoader;
import com.amp39.player.ui.songs.SongsAdapter;
import com.amp39.player.utils.CoverSignatureManager;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** Fila de tarjetas de Inicio: canciones, mezclas, artistas o historial. */
class HomeAdapter extends RecyclerView.Adapter<HomeAdapter.Holder> {

    static final class Card {
        final Song cover;
        final String title;
        final String subtitle;
        final String badge;
        final Runnable action;

        Card(Song cover, String title, String subtitle, String badge, Runnable action) {
            this.cover = cover;
            this.title = title;
            this.subtitle = subtitle;
            this.badge = badge;
            this.action = action;
        }

        private String signature() {
            return cover.getId() + "|" + title + "|" + subtitle + "|" + badge
                    + "|" + cover.getCustomCoverPath();
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView cover;
        final TextView title;
        final TextView subtitle;
        final TextView badge;

        Holder(View view) {
            super(view);
            cover = view.findViewById(R.id.ivCover);
            title = view.findViewById(R.id.tvTitle);
            subtitle = view.findViewById(R.id.tvSubtitle);
            badge = view.findViewById(R.id.tvBadge);
        }
    }

    private final int layout;
    private final boolean circle;
    private List<Card> cards = new ArrayList<>();
    private String shown = "";
    /** Cantidad de bloques de carga que se muestran mientras llegan los datos (0 = ninguno). */
    private int placeholders = 0;

    HomeAdapter(@LayoutRes int layout) {
        this.layout = layout;
        this.circle = layout == R.layout.item_home_artist;
    }

    /** Bloques grises parpadeando: la fila se ve "llena" desde el primer cuadro. */
    void showPlaceholders(int count) {
        placeholders = count;
        cards = new ArrayList<>();
        shown = "";
        notifyDataSetChanged();
    }

    boolean isShowingPlaceholders() { return placeholders > 0; }

    void submit(List<Card> items) {
        if (placeholders > 0) {
            placeholders = 0;
            shown = "";             // fuerza el cambio de bloques a contenido real
        }
        StringBuilder signature = new StringBuilder();
        for (Card c : items) signature.append(c.signature()).append(';');
        boolean same = signature.toString().equals(shown);
        shown = signature.toString();
        cards = items;           // las acciones siempre quedan al día
        if (!same) notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        if (placeholders > 0) { bindPlaceholder(holder, position); return; }
        clearPlaceholder(holder);
        Card card = cards.get(position);
        holder.title.setText(card.title);
        if (holder.subtitle != null) holder.subtitle.setText(card.subtitle);
        if (holder.badge != null) {
            holder.badge.setText(card.badge);
            holder.badge.setVisibility(card.badge == null ? View.GONE : View.VISIBLE);
        }
        if (circle) {
            Glide.with(holder.cover)
                    .load(SongsAdapter.resolveCoverSource(card.cover))
                    .signature(CoverSignatureManager.getInstance(holder.cover.getContext())
                            .signatureFor(card.cover.getId()))
                    .circleCrop()
                    .placeholder(R.drawable.ic_default_album_art)
                    .error(R.drawable.ic_default_album_art)
                    .into(holder.cover);
        } else {
            CoverLoader.load(holder.cover, card.cover);
        }
        holder.itemView.setOnClickListener(v -> {
            int current = holder.getBindingAdapterPosition();
            if (current != RecyclerView.NO_POSITION) cards.get(current).action.run();
        });
    }

    private void bindPlaceholder(Holder h, int position) {
        Glide.with(h.cover).clear(h.cover);
        h.cover.setImageDrawable(null);
        h.cover.setBackgroundResource(circle ? R.drawable.bg_skeleton_oval : R.drawable.bg_skeleton);
        block(h.title);
        block(h.subtitle);
        if (h.badge != null) h.badge.setVisibility(View.GONE);
        h.itemView.setOnClickListener(null);
        h.itemView.setClickable(false);
        android.animation.ObjectAnimator pulse = (android.animation.ObjectAnimator) h.itemView.getTag(R.id.dynamic_theme_listener);
        if (pulse == null) {
            pulse = android.animation.ObjectAnimator.ofFloat(h.itemView, View.ALPHA, 1f, 0.45f);
            pulse.setDuration(750);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            h.itemView.setTag(R.id.dynamic_theme_listener, pulse);
        }
        pulse.start();
        pulse.setCurrentPlayTime((position * 140L) % 1500);   // ola escalonada entre tarjetas
    }

    private static void block(TextView t) {
        if (t == null) return;
        t.setText("                    ");
        t.setBackgroundResource(R.drawable.bg_skeleton);
        t.setVisibility(View.VISIBLE);
    }

    private void clearPlaceholder(Holder h) {
        android.animation.ObjectAnimator pulse = (android.animation.ObjectAnimator) h.itemView.getTag(R.id.dynamic_theme_listener);
        if (pulse != null) { pulse.cancel(); h.itemView.setTag(R.id.dynamic_theme_listener, null); }
        h.itemView.setAlpha(1f);
        h.itemView.setClickable(true);
        h.cover.setBackground(null);
        h.title.setBackground(null);
        if (h.subtitle != null) h.subtitle.setBackground(null);
    }

    @Override
    public void onViewRecycled(@NonNull Holder h) {
        android.animation.ObjectAnimator pulse = (android.animation.ObjectAnimator) h.itemView.getTag(R.id.dynamic_theme_listener);
        if (pulse != null) { pulse.cancel(); h.itemView.setTag(R.id.dynamic_theme_listener, null); }
        super.onViewRecycled(h);
    }

    @Override
    public int getItemCount() { return placeholders > 0 ? placeholders : cards.size(); }
}
