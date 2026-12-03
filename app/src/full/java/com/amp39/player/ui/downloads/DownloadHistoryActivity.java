package com.amp39.player.ui.downloads;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.amp39.player.R;
import com.amp39.player.downloads.DownloadItem;
import com.amp39.player.downloads.DownloadQueue;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.theme.DynamicDialogBuilder;
import com.amp39.player.utils.ActivityTransitions;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Historial completo de descargas. Filtro Audio / Video, búsqueda por nombre y, por cada
 * descarga, las opciones Eliminar, Compartir y Copiar enlace.
 */
public class DownloadHistoryActivity extends BaseActivity {

    private static final int MENU_CLEAR = 1;

    private DownloadHistoryAdapter adapter;
    private TextView empty;
    private TextInputEditText search;
    private Chip chipAudio, chipVideo;
    private List<DownloadItem> all = new ArrayList<>();

    @Override
    protected boolean usesDynamicColors() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_download_history);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> {
            finish();
            ActivityTransitions.back(this);
        });
        toolbar.getMenu().add(Menu.NONE, MENU_CLEAR, Menu.NONE, R.string.dl_clear)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != MENU_CLEAR) return false;
            confirmClear();
            return true;
        });

        empty = findViewById(R.id.tvEmpty);
        search = findViewById(R.id.etSearch);

        // Filtro: Audio o Video (sin ninguno marcado se ve todo).
        ChipGroup group = findViewById(R.id.chipGroup);
        group.setSingleSelection(true);
        group.setSelectionRequired(false);
        chipAudio = chip(group, R.string.dl_filter_audio);
        chipVideo = chip(group, R.string.dl_filter_video);
        group.setOnCheckedStateChangeListener((g, ids) -> applyFilter());

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { applyFilter(); }
        });

        adapter = new DownloadHistoryAdapter(this::showOptions);
        RecyclerView list = findViewById(R.id.rvHistory);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        DownloadQueue queue = DownloadQueue.getInstance();
        queue.load(this);
        queue.getItems().observe(this, items -> {
            all = items != null ? items : new ArrayList<>();
            applyFilter();
        });
    }

    private Chip chip(ChipGroup group, int label) {
        Chip c = (Chip) LayoutInflater.from(this).inflate(R.layout.item_home_chip, group, false);
        c.setId(View.generateViewId());
        c.setText(label);
        c.setCheckable(true);
        group.addView(c);
        return c;
    }

    private void applyFilter() {
        String q = search.getText() != null
                ? search.getText().toString().trim().toLowerCase(Locale.getDefault()) : "";
        boolean onlyAudio = chipAudio.isChecked();
        boolean onlyVideo = chipVideo.isChecked();
        List<DownloadItem> shown = new ArrayList<>();
        for (DownloadItem it : all) {
            if (onlyAudio && it.video) continue;
            if (onlyVideo && !it.video) continue;
            if (!q.isEmpty() && !it.title.toLowerCase(Locale.getDefault()).contains(q)) continue;
            shown.add(it);
        }
        adapter.submit(shown);
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ── Opciones de cada descarga ─────────────────────────────────────────────

    private void showOptions(DownloadItem item) {
        String[] options = {
                getString(R.string.dl_opt_delete),
                getString(R.string.dl_opt_share),
                getString(R.string.dl_opt_copy)
        };
        new DynamicDialogBuilder(this)
                .setTitle(item.title)
                .setItems(options, (d, which) -> {
                    if (which == 0) confirmDelete(item);
                    else if (which == 1) share(item);
                    else copyLink(item);
                })
                .show();
    }

    private void confirmDelete(DownloadItem item) {
        new DynamicDialogBuilder(this)
                .setTitle(R.string.dl_opt_delete)
                .setMessage(R.string.dl_delete_msg)
                .setPositiveButton(R.string.dl_opt_delete,
                        (d, w) -> DownloadQueue.getInstance().remove(this, item.id))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void copyLink(DownloadItem item) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("enlace", item.url));
        Toast.makeText(this, R.string.dl_link_copied, Toast.LENGTH_SHORT).show();
    }

    /** Comparte el archivo descargado; si no se conoce (descargas antiguas o fallidas), el enlace. */
    private void share(DownloadItem item) {
        Intent send = new Intent(Intent.ACTION_SEND);
        if (item.fileUri != null && item.status == DownloadItem.Status.COMPLETED) {
            Uri uri = Uri.parse(item.fileUri);
            send.setType(item.video ? "video/*" : "audio/*");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.setClipData(ClipData.newRawUri(item.title, uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, item.url);
        }
        try {
            startActivity(Intent.createChooser(send, getString(R.string.dl_opt_share)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.dl_share_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmClear() {
        new DynamicDialogBuilder(this)
                .setTitle(R.string.dl_clear)
                .setMessage(R.string.dl_clear_msg)
                .setPositiveButton(R.string.dl_clear,
                        (d, w) -> DownloadQueue.getInstance().clearFinished(this))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
