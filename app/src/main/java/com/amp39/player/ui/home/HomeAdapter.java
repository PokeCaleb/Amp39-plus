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

    HomeAdapter(@LayoutRes int layout) {
        this.layout = layout;
        this.circle = layout == R.layout.item_home_artist;
    }

    void submit(List<Card> items) {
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

    @Override
    public int getItemCount() { return cards.size(); }
}
