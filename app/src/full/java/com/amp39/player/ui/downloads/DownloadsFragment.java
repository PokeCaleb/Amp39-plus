package com.amp39.player.ui.downloads;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.amp39.player.R;
import com.amp39.player.downloads.DownloadEngine;
import com.amp39.player.downloads.DownloadItem;
import com.amp39.player.downloads.DownloadPrefs;
import com.amp39.player.downloads.DownloadQueue;
import com.amp39.player.ui.common.SectionFragment;
import com.amp39.player.ui.folders.FoldersActivity;
import com.amp39.player.utils.FolderPrefs;
import com.amp39.player.utils.FolderPrefs.Kind;
import com.bumptech.glide.Glide;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Descargas: pega un enlace, elige audio o video y se añade a la cola. La carpeta de destino sale
 * de Ajustes → Carpetas; los ajustes de calidad y formato, de "Ajustes de descarga".
 */
public class DownloadsFragment extends SectionFragment {

    private static final String ARG_STANDALONE = "standalone";

    private static final int RECENT_LIMIT = 3;
    private static final Pattern URL = Pattern.compile("https?://\\S+");

    private TextInputEditText link;
    private TextInputLayout linkLayout;
    private MaterialButtonToggleGroup type;
    private TextView destination, empty;
    private View previewCard;
    private MaterialButton analyzeBtn;
    private DownloadsAdapter adapter;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private View root;
    private boolean rightsShown;

    /** @param standalone true cuando se abre sola (al compartir un enlace) y necesita volver. */
    public static DownloadsFragment newInstance(boolean standalone) {
        DownloadsFragment fragment = new DownloadsFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_STANDALONE, standalone);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.activity_downloads, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        root = view;
        if (getArguments() != null && getArguments().getBoolean(ARG_STANDALONE)) {
            MaterialToolbar toolbar = findViewById(R.id.toolbar);
            toolbar.setNavigationIcon(R.drawable.ic_keyboard_arrow_down);
            toolbar.setNavigationOnClickListener(v -> requireActivity().finish());
        }
        link = findViewById(R.id.dl_link);
        linkLayout = findViewById(R.id.dl_link_layout);
        type = findViewById(R.id.dl_type);
        destination = findViewById(R.id.dl_destination);
        empty = findViewById(R.id.dl_empty);
        previewCard = findViewById(R.id.dl_preview_card);
        analyzeBtn = findViewById(R.id.dl_analyze);

        type.check(DownloadPrefs.lastWasVideo(requireContext()) ? R.id.dl_type_video : R.id.dl_type_audio);
        type.addOnButtonCheckedListener((group, checkedId, isChecked) -> { if (isChecked) updateDestination(); });

        findViewById(R.id.dl_paste).setOnClickListener(v -> pasteFromClipboard());
        analyzeBtn.setOnClickListener(v -> analyze());
        findViewById(R.id.dl_change_folder).setOnClickListener(v -> openFolders());
        findViewById(R.id.dl_button).setOnClickListener(v -> onDownloadClicked());
        findViewById(R.id.dl_settings).setOnClickListener(v -> {
            openScreen(DownloadSettingsActivity.class);
        });
        DownloadQueue.getInstance().load(requireContext());
        findViewById(R.id.dl_history).setOnClickListener(v -> openScreen(DownloadHistoryActivity.class));

        adapter = new DownloadsAdapter(new DownloadsAdapter.Listener() {
            @Override public void onCancel(long id) { DownloadQueue.getInstance().cancel(requireContext(), id); }
            @Override public void onRetry(long id) { DownloadQueue.getInstance().retry(requireContext(), id); }
        });
        RecyclerView list = findViewById(R.id.dl_list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        DownloadQueue.getInstance().getItems().observe(getViewLifecycleOwner(), items -> {
            // Aquí solo se ven las últimas 3 (y siempre las que están en curso); el resto,
            // en la pantalla de historial.
            List<DownloadItem> shown = new java.util.ArrayList<>();
            if (items != null) {
                int active = 0;
                for (DownloadItem it : items) if (it.isActive()) active++;
                int limit = Math.max(RECENT_LIMIT, active);
                for (int i = 0; i < items.size() && i < limit; i++) shown.add(items.get(i));
            }
            adapter.submit(shown);
            empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        });
        setupAutoAnalyze();

        updateDestination();
        handleSharedText(requireActivity().getIntent());
    }

    @Override
    public void onResume() {
        super.onResume();
        updateDestination();   // por si se cambió la carpeta en Ajustes
        // El aviso aparece la primera vez que se entra a la sección, no al abrir la app.
        if (!rightsShown && !FolderPrefs.isRightsAcknowledged(requireContext())) {
            rightsShown = true;
            showRightsNotice();
        }
    }

    @Override
    public void onDestroyView() {
        auto.removeCallbacksAndMessages(null);
        root = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private <T extends View> T findViewById(int id) { return root.findViewById(id); }

    // ── Enlace ────────────────────────────────────────────────────────────────

    /** Enlace compartido desde otra app (Compartir → Amp39). */
    void handleSharedText(Intent intent) {
        if (root == null || intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        String url = extractUrl(text);
        if (url != null) link.setText(url);
    }

    private static String extractUrl(String text) {
        if (text == null) return null;
        Matcher m = URL.matcher(text);
        return m.find() ? m.group() : null;
    }

    private String currentUrl() {
        String raw = link.getText() != null ? link.getText().toString().trim() : "";
        return extractUrl(raw);
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager)
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null) return;
        ClipData clip = cm.getPrimaryClip();
        CharSequence text = clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(requireContext()) : null;
        if (text != null) link.setText(text.toString().trim());
    }

    // ── Vista previa ──────────────────────────────────────────────────────────

    private final android.os.Handler auto = new android.os.Handler(android.os.Looper.getMainLooper());
    private String analyzedUrl;

    /** El enlace se analiza solo al pegarlo o escribirlo: cuando se pulsa Descargar ya está listo. */
    private void setupAutoAnalyze() {
        link.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                auto.removeCallbacksAndMessages(null);
                String url = currentUrl();
                if (url == null) {
                    analyzedUrl = null;
                    previewInfo = null;
                    if (previewCard != null) previewCard.setVisibility(View.GONE);
                    return;
                }
                linkLayout.setError(null);
                if (url.equals(analyzedUrl)) return;
                auto.postDelayed(() -> {
                    if (isAdded() && root != null && url.equals(currentUrl()) && DownloadEngine.isReady()) {
                        analyzedUrl = url;
                        analyze(true);
                    }
                }, 500);
            }
        });
    }

    private void analyze() { analyze(false); }

    private void analyze(boolean silent) {
        final String url = currentUrl();
        if (url == null) { if (!silent) linkLayout.setError(getString(R.string.dl_invalid_link)); return; }
        linkLayout.setError(null);
        if (silent ? !DownloadEngine.isReady() : !engineReady()) return;
        analyzedUrl = url;

        analyzeBtn.setEnabled(false);
        analyzeBtn.setText(R.string.dl_analyzing);
        final View screen = root;
        final Context app = requireContext().getApplicationContext();
        io.execute(() -> {
            DownloadEngine.Info info = null;
            String error = null;
            try { info = DownloadEngine.fetchInfo(app, url); }
            catch (Exception e) { error = e.getMessage() != null ? e.getMessage() : e.toString(); }
            final DownloadEngine.Info result = info;
            final String err = error;
            screen.post(() -> {
                if (root != screen || !isAdded()) return;
                analyzeBtn.setEnabled(true);
                analyzeBtn.setText(R.string.dl_analyze);
                if (!url.equals(currentUrl())) return;       // el enlace cambió mientras se analizaba
                if (result == null) {
                    analyzedUrl = null;
                    if (silent) return;                       // el análisis automático no molesta con avisos
                    String shortErr = err != null && err.length() > 160 ? err.substring(0, 160) + "…" : err;
                    Toast.makeText(app, app.getString(R.string.dl_analyze_failed, shortErr), Toast.LENGTH_LONG).show();
                    return;
                }
                showPreview(result);
            });
        });
    }

    private DownloadEngine.Info previewInfo;
    private String previewUrl;

    private void showPreview(DownloadEngine.Info info) {
        previewInfo = info;
        previewUrl = currentUrl();
        ((TextView) findViewById(R.id.dl_preview_title)).setText(info.title);
        String meta = info.uploader == null ? "" : info.uploader;
        if (info.durationSeconds > 0) {
            String d = formatDuration(info.durationSeconds);
            meta = meta.isEmpty() ? d : meta + " · " + d;
        }
        ((TextView) findViewById(R.id.dl_preview_meta)).setText(meta);
        ImageView thumb = findViewById(R.id.dl_thumb);
        if (info.thumbnail != null && !info.thumbnail.isEmpty()) Glide.with(this).load(info.thumbnail).into(thumb);
        else thumb.setImageDrawable(null);
        previewCard.setVisibility(View.VISIBLE);
    }

    private static String formatDuration(long seconds) {
        long h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        return h > 0 ? String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s)
                : String.format(Locale.getDefault(), "%d:%02d", m, s);
    }

    // ── Descargar ─────────────────────────────────────────────────────────────

    private boolean isVideo() { return type.getCheckedButtonId() == R.id.dl_type_video; }

    private Kind currentKind() { return isVideo() ? Kind.VIDEO_DOWNLOADS : Kind.MUSIC_DOWNLOADS; }

    private void updateDestination() {
        String name = FolderPrefs.getName(requireContext(), currentKind());
        destination.setText(name != null ? getString(R.string.dl_saves_in, name) : getString(R.string.dl_folder_missing));
    }

    private void openFolders() {
        openScreen(FoldersActivity.class);
    }

    /** El motor se prepara en segundo plano al abrir la app; si aún no está listo se avisa. */
    private boolean engineReady() {
        if (DownloadEngine.isReady()) return true;
        String error = DownloadEngine.getInitError();
        if (error != null) {
            new com.amp39.player.ui.theme.DynamicDialogBuilder(requireContext())
                    .setMessage(getString(R.string.dl_engine_error, error))
                    .setPositiveButton(R.string.dl_rights_ok, null)
                    .show();
        } else {
            Toast.makeText(requireContext(), R.string.dl_engine_preparing, Toast.LENGTH_LONG).show();
        }
        return false;
    }

    private void onDownloadClicked() {
        final String url = currentUrl();
        if (url == null) { linkLayout.setError(getString(R.string.dl_invalid_link)); return; }
        linkLayout.setError(null);

        if (!FolderPrefs.isSet(requireContext(), currentKind())) {
            openFolders();   // sin carpeta de destino no se puede descargar
            return;
        }
        if (!engineReady()) return;

        DownloadPrefs.setLastWasVideo(requireContext(), isVideo());
        DownloadEngine.Info preview = previewInfo != null && url.equals(previewUrl) ? previewInfo : null;
        DownloadQueue.getInstance().enqueue(requireContext(), url, isVideo(),
                preview != null ? preview.title : null, preview != null ? preview.thumbnail : null);
        Toast.makeText(requireContext(), R.string.dl_queued, Toast.LENGTH_SHORT).show();
        analyzedUrl = null;
        link.setText("");
        previewCard.setVisibility(View.GONE);
    }

    private void showRightsNotice() {
        new com.amp39.player.ui.theme.DynamicDialogBuilder(requireContext())
                .setTitle(R.string.dl_rights_title)
                .setMessage(R.string.dl_rights_msg)
                .setCancelable(false)
                .setPositiveButton(R.string.dl_rights_ok, (d, w) -> FolderPrefs.setRightsAcknowledged(requireContext()))
                .show();
    }
}
