package com.amp39.player.ui.downloads;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.downloads.DownloadItem;
import com.bumptech.glide.Glide;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Lista del historial completo: miniatura, nombre, tipo y fecha, con un menú por descarga. */
class DownloadHistoryAdapter extends RecyclerView.Adapter<DownloadHistoryAdapter.VH> {

    interface Listener { void onMore(DownloadItem item); }

    private final List<DownloadItem> items = new ArrayList<>();
    private final Listener listener;

    DownloadHistoryAdapter(Listener listener) {
        this.listener = listener;
        setHasStableIds(true);
    }

    @Override public long getItemId(int position) { return items.get(position).id; }

    @SuppressLint("NotifyDataSetChanged")
    void submit(List<DownloadItem> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_download_history, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final DownloadItem it = items.get(position);
        h.title.setText(it.title);

        String type = it.video ? h.itemView.getContext().getString(R.string.dl_filter_video)
                : h.itemView.getContext().getString(R.string.dl_filter_audio);
        StringBuilder meta = new StringBuilder(type);
        if (it.date > 0) {
            meta.append(" · ").append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(it.date)));
        }
        switch (it.status) {
            case FAILED:   meta.append(" · ").append(h.itemView.getContext().getString(R.string.dl_status_failed)); break;
            case CANCELED: meta.append(" · ").append(h.itemView.getContext().getString(R.string.dl_status_canceled)); break;
            case QUEUED:
            case DOWNLOADING:
            case PROCESSING: meta.append(" · ").append(h.itemView.getContext().getString(R.string.dl_status_processing)); break;
            default: break;
        }
        h.meta.setText(meta);

        String thumb = it.thumbnail;
        if (thumb == null) {
            Glide.with(h.thumb).clear(h.thumb);
            h.thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            h.thumb.setImageResource(R.drawable.ic_download);
        } else {
            h.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Glide.with(h.thumb).load(thumb).into(h.thumb);
        }
        View.OnClickListener open = v -> listener.onMore(it);
        h.more.setOnClickListener(open);
        h.itemView.setOnClickListener(open);
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final TextView title, meta;
        final ImageButton more;
        VH(@NonNull View v) {
            super(v);
            thumb = v.findViewById(R.id.hi_thumb);
            title = v.findViewById(R.id.hi_title);
            meta = v.findViewById(R.id.hi_meta);
            more = v.findViewById(R.id.hi_more);
        }
    }
}
