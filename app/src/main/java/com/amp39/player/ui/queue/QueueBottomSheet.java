package com.amp39.player.ui.queue;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.amp39.player.R;
import com.amp39.player.utils.PlayerManager;

/**
 * Cola de reproducción: ver qué sigue, tocar para saltar, arrastrar para reordenar y quitar
 * con el botón o deslizando la fila.
 */
public class QueueBottomSheet extends com.amp39.player.ui.theme.DynamicBottomSheet {

    public static void show(FragmentManager fm) {
        new QueueBottomSheet().show(fm, "queue");
    }

    private QueueAdapter adapter;
    private ItemTouchHelper touchHelper;
    private int dragFrom = -1;
    private int dragTo = -1;
    private boolean dragging = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.bottom_sheet_queue, container, false);
        // Altura mínima: ~70 % de la pantalla, para que haya espacio para la lista.
        root.setMinimumHeight((int) (requireContext().getResources()
                .getDisplayMetrics().heightPixels * 0.7f));

        final PlayerManager pm = PlayerManager.getInstance();
        final TextView title = root.findViewById(R.id.queue_title);
        final TextView empty = root.findViewById(R.id.queue_empty);
        final View hint = root.findViewById(R.id.queue_hint);
        final RecyclerView list = root.findViewById(R.id.queue_list);

        adapter = new QueueAdapter(new QueueAdapter.Listener() {
            @Override public void onPlay(int position) { pm.playQueueIndex(position); }

            @Override public void onRemove(int position) {
                adapter.removeLocal(position);
                pm.removeAt(position);
            }

            @Override public void onStartDrag(RecyclerView.ViewHolder holder) {
                if (touchHelper != null) touchHelper.startDrag(holder);
            }
        });
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);

        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {

            @Override public boolean isLongPressDragEnabled() { return false; }

            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
                if (dragFrom == -1) dragFrom = from;   // posición de origen, solo la primera vez
                dragTo = to;
                adapter.move(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
                int pos = vh.getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION) return;
                adapter.removeLocal(pos);
                pm.removeAt(pos);
            }

            @Override
            public void onSelectedChanged(@Nullable RecyclerView.ViewHolder vh, int actionState) {
                super.onSelectedChanged(vh, actionState);
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) dragging = true;
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                // Al soltar se aplica UN solo movimiento (origen → destino final).
                if (dragFrom != -1 && dragTo != -1 && dragFrom != dragTo) {
                    pm.moveInQueue(dragFrom, dragTo);
                }
                dragFrom = -1;
                dragTo = -1;
                dragging = false;
            }
        });
        touchHelper.attachToRecyclerView(list);

        pm.getQueueLive().observe(getViewLifecycleOwner(), songs -> {
            int n = songs != null ? songs.size() : 0;
            title.setText(getString(R.string.queue_title, n));
            empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
            hint.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
            if (!dragging) adapter.setItems(songs);
        });
        pm.getCurrentSong().observe(getViewLifecycleOwner(),
                song -> adapter.setCurrentSongId(song != null ? song.getId() : -1L));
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
    }
}
