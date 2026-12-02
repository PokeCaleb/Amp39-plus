package com.amp39.player.ui.lyrics;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amp39.player.R;
import com.amp39.player.utils.LrcParser;
import java.util.ArrayList;
import java.util.List;

/** Líneas de la letra. En modo sincronizado resalta la línea actual y permite tocar para saltar. */
class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.VH> {

    interface Listener { void onLineClick(long timeMs); }

    private final List<LrcParser.Line> lines = new ArrayList<>();
    private boolean synced = false;
    private int current = -1;
    private final Listener listener;

    LyricsAdapter(Listener listener) { this.listener = listener; }

    @SuppressLint("NotifyDataSetChanged")
    void setLines(List<LrcParser.Line> newLines, boolean synced) {
        lines.clear();
        if (newLines != null) lines.addAll(newLines);
        this.synced = synced;
        this.current = -1;
        notifyDataSetChanged();
    }

    void setCurrent(int index) {
        if (index == current) return;
        int old = current;
        current = index;
        if (old >= 0 && old < lines.size()) notifyItemChanged(old);
        if (index >= 0 && index < lines.size()) notifyItemChanged(index);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_lyric_line, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        LrcParser.Line line = lines.get(position);
        TextView tv = h.text;
        tv.setText(line.text.isEmpty() && synced ? "♪" : line.text);

        if (synced) {
            boolean active = position == current;
            tv.setTag(active ? "accentText" : "secondaryText");
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, active ? 22f : 18f);
            tv.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            tv.setOnClickListener(v -> listener.onLineClick(line.timeMs));
            tv.setClickable(true);
        } else {
            tv.setTag("primaryText");
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            tv.setTypeface(null, Typeface.NORMAL);
            tv.setOnClickListener(null);
            tv.setClickable(false);
        }
        com.amp39.player.ui.theme.DynamicTheme.refresh(tv);
    }

    @Override
    public int getItemCount() { return lines.size(); }

    /** Índice de la línea que corresponde a esa posición (la última con tiempo ≤ posición). */
    int indexForPosition(long positionMs) {
        int idx = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).timeMs <= positionMs) idx = i; else break;
        }
        return idx;
    }

    boolean isSynced() { return synced; }

    static class VH extends RecyclerView.ViewHolder {
        final TextView text;
        VH(@NonNull View v) {
            super(v);
            text = v.findViewById(R.id.lyric_text);
        }
    }
}
