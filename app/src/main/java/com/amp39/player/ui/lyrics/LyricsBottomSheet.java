package com.amp39.player.ui.lyrics;

import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.utils.LyricsLoader;
import com.amp39.player.utils.PlayerManager;

/**
 * Letra de la canción que suena: sincronizada (resalta la línea actual y sigue la música) si tiene
 * tiempos, o texto simple. También permite pegar o editar la letra a mano.
 */
public class LyricsBottomSheet extends com.amp39.player.ui.theme.DynamicBottomSheet {

    public static void show(FragmentManager fm) {
        new LyricsBottomSheet().show(fm, "lyrics");
    }

    private static final long TICK_MS = 300L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LyricsAdapter adapter;
    private RecyclerView list;
    private TextView title;
    private TextView source;
    private TextView empty;
    private Song song;
    private LyricsLoader.Result result;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            followPlayback();
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.bottom_sheet_lyrics, container, false);
        root.setMinimumHeight((int) (requireContext().getResources()
                .getDisplayMetrics().heightPixels * 0.75f));

        title = root.findViewById(R.id.lyrics_title);
        source = root.findViewById(R.id.lyrics_source);
        empty = root.findViewById(R.id.lyrics_empty);
        list = root.findViewById(R.id.lyrics_list);
        View editBtn = root.findViewById(R.id.lyrics_edit);

        adapter = new LyricsAdapter(timeMs -> PlayerManager.getInstance().seekTo(timeMs));
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        editBtn.setOnClickListener(v -> showEditDialog());

        PlayerManager.getInstance().getCurrentSong().observe(getViewLifecycleOwner(), s -> {
            if (s == null) { dismissAllowingStateLoss(); return; }
            if (song == null || song.getId() != s.getId()) {
                song = s;
                loadLyrics();
            }
        });
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) dialog).getBehavior();
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        handler.post(ticker);
    }

    @Override
    public void onStop() {
        handler.removeCallbacks(ticker);
        super.onStop();
    }

    // ── Carga ─────────────────────────────────────────────────────────────────

    private void loadLyrics() {
        if (song == null) return;
        final Song target = song;
        title.setText(target.getDisplayTitle());
        source.setText(R.string.lyrics_loading);
        empty.setVisibility(View.GONE);
        adapter.setLines(null, false);
        currentIndexShown = -1;

        LyricsLoader.load(requireContext(), target, r -> {
            // La pantalla pudo cerrarse o cambiar de canción mientras se buscaba.
            if (!isAdded() || getView() == null || song == null || song.getId() != target.getId()) return;
            result = r;
            if (r == null) {
                source.setText("");
                empty.setText(R.string.lyrics_none);
                empty.setVisibility(View.VISIBLE);
                adapter.setLines(null, false);
                return;
            }
            empty.setVisibility(View.GONE);
            source.setText(sourceLabel(r.source) + (r.synced ? " · " + getString(R.string.lyrics_synced) : ""));
            adapter.setLines(r.lines, r.synced);
            followPlayback();
        });
    }

    private int sourceLabel(LyricsLoader.Source s) {
        switch (s) {
            case SAVED:   return R.string.lyrics_source_saved;
            case SIDECAR: return R.string.lyrics_source_file;
            default:      return R.string.lyrics_source_tag;
        }
    }

    /** Resalta y centra la línea que corresponde a la posición actual de la música. */
    private void followPlayback() {
        if (adapter == null || !adapter.isSynced() || list == null) return;
        int idx = adapter.indexForPosition(PlayerManager.getInstance().getPositionMs());
        if (idx < 0) return;
        boolean changed = idx != currentIndexShown;
        adapter.setCurrent(idx);
        if (changed) {
            currentIndexShown = idx;
            RecyclerView.LayoutManager lm = list.getLayoutManager();
            if (lm instanceof LinearLayoutManager) {
                ((LinearLayoutManager) lm).scrollToPositionWithOffset(idx, Math.max(0, list.getHeight() / 3));
            }
        }
    }

    private int currentIndexShown = -1;

    // ── Editar / pegar letra ─────────────────────────────────────────────────

    private void showEditDialog() {
        if (song == null) return;
        final Song target = song;
        final EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(8);
        input.setMaxLines(14);
        input.setHint(R.string.lyrics_hint);
        String saved = LyricsLoader.readSaved(requireContext(), target.getId());
        input.setText(saved != null ? saved : (result != null ? result.raw : ""));

        FrameLayout box = new FrameLayout(requireContext());
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);

        new com.amp39.player.ui.theme.DynamicDialogBuilder(requireContext())
                .setTitle(R.string.lyrics_edit)
                .setView(box)
                .setPositiveButton(R.string.lyrics_save, (d, w) -> {
                    LyricsLoader.saveUserLyrics(requireContext(), target.getId(),
                            input.getText() != null ? input.getText().toString() : "");
                    loadLyrics();
                })
                .setNeutralButton(R.string.lyrics_remove, (d, w) -> {
                    LyricsLoader.saveUserLyrics(requireContext(), target.getId(), "");
                    loadLyrics();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
