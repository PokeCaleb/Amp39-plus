package com.amp39.player.ui.downloads;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amp39.player.R;
import com.amp39.player.downloads.DownloadItem;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Lista de descargas con su estado, progreso y botón de cancelar o reintentar. */
class DownloadsAdapter extends RecyclerView.Adapter<DownloadsAdapter.VH> {

    interface Listener {
        void onCancel(long id);
        void onRetry(long id);
    }

    private final List<DownloadItem> items = new ArrayList<>();
    private final Listener listener;

    DownloadsAdapter(Listener listener) {
        this.listener = listener;
        setHasStableIds(true);   // cada fila conserva su vista al refrescar el avance
    }

    @Override
    public long getItemId(int position) { return items.get(position).id; }

    @SuppressLint("NotifyDataSetChanged")
    void submit(List<DownloadItem> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final DownloadItem it = items.get(position);
        Context ctx = h.itemView.getContext();
        h.title.setText(it.title);
        String thumb = it.thumbnail;
        // El avance refresca la fila varias veces por segundo: la miniatura solo se pide una vez.
        if (thumb == null ? h.thumbShown != null : !thumb.equals(h.thumbShown)) {
            h.thumbShown = thumb;
            if (thumb == null) {
                com.bumptech.glide.Glide.with(h.thumb).clear(h.thumb);
                h.thumb.setImageResource(R.drawable.ic_download);
                h.thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            } else {
                h.thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                com.bumptech.glide.Glide.with(h.thumb).load(thumb).into(h.thumb);
            }
        }

        boolean running = it.status == DownloadItem.Status.DOWNLOADING;
        if (running || it.status == DownloadItem.Status.PROCESSING) {
            boolean indeterminate = !running || it.progress <= 0;
            if (h.progress.isIndeterminate() != indeterminate) {
                // Material no permite pasar a "indeterminado" mientras la barra está visible.
                h.progress.setVisibility(View.GONE);
                h.progress.setIndeterminate(indeterminate);
            }
            if (!indeterminate) h.progress.setProgressCompat(it.progress, false);
            h.progress.setVisibility(View.VISIBLE);
        } else {
            h.progress.setVisibility(View.GONE);
        }

        h.error.setVisibility(View.GONE);
        h.action.setVisibility(View.GONE);
        switch (it.status) {
            case QUEUED:
                h.status.setText(R.string.dl_status_queued);
                showAction(h, ctx.getString(R.string.dl_cancel), () -> listener.onCancel(it.id));
                break;
            case DOWNLOADING:
                h.status.setText(ctx.getString(R.string.dl_status_downloading, Math.max(it.progress, 0)));
                showAction(h, ctx.getString(R.string.dl_cancel), () -> listener.onCancel(it.id));
                break;
            case PROCESSING:
                h.status.setText(R.string.dl_status_processing);
                break;
            case COMPLETED:
                h.status.setText(R.string.dl_status_completed);
                break;
            case FAILED:
                h.status.setText(R.string.dl_status_failed);
                if (it.error != null) {
                    h.error.setText(it.error);
                    h.error.setVisibility(View.VISIBLE);
                }
                showAction(h, ctx.getString(R.string.dl_retry), () -> listener.onRetry(it.id));
                break;
            case CANCELED:
                h.status.setText(R.string.dl_status_canceled);
                showAction(h, ctx.getString(R.string.dl_retry), () -> listener.onRetry(it.id));
                break;
        }
        // En el historial se añade la fecha en que terminó.
        if (it.isFinished() && it.date > 0) {
            h.status.setText(h.status.getText() + " · "
                    + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(new Date(it.date)));
        }
    }

    private void showAction(VH h, String label, Runnable onClick) {
        h.action.setText(label);
        h.action.setVisibility(View.VISIBLE);
        h.action.setOnClickListener(v -> onClick.run());
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final android.widget.ImageView thumb;
        String thumbShown;
        final TextView title, status, error;
        final LinearProgressIndicator progress;
        final MaterialButton action;

        VH(@NonNull View v) {
            super(v);
            thumb = v.findViewById(R.id.dl_item_thumb);
            title = v.findViewById(R.id.dl_item_title);
            status = v.findViewById(R.id.dl_item_status);
            progress = v.findViewById(R.id.dl_item_progress);
            error = v.findViewById(R.id.dl_item_error);
            action = v.findViewById(R.id.dl_item_action);
        }
    }
}
