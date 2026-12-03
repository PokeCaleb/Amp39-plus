package com.amp39.player.ui.downloads;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.amp39.player.R;
import com.amp39.player.downloads.DownloadEngine;
import com.amp39.player.downloads.DownloadPrefs;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.theme.DynamicTheme;
import com.amp39.player.utils.ThemeColors;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ajustes de descarga (equivalentes a los de Seal): formato y calidad de audio y video, carátula,
 * subtítulos, listas, velocidad, descargas simultáneas y actualización de yt-dlp. La pantalla se
 * arma por código y se reconstruye al cambiar un valor para refrescar los resúmenes.
 */
public class DownloadSettingsActivity extends BaseActivity {

    private interface Choice { void onChosen(int index); }
    private interface Toggle { void onChanged(boolean checked); }

    private LinearLayout content;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override
    protected boolean usesDynamicColors() { return true; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setTag("bg");

        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.ds_title);
        toolbar.setTag("textTitle");
        toolbar.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(toolbar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(8), dp(8), dp(8), dp(32));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        build();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void build() {
        content.removeAllViews();

        // ── Audio ──
        section(R.string.ds_section_audio);
        row(R.string.ds_audio_format, DownloadPrefs.audioFormat(this).toUpperCase(Locale.ROOT), () ->
                choose(R.string.ds_audio_format, upper(DownloadPrefs.AUDIO_FORMATS),
                        indexOf(DownloadPrefs.AUDIO_FORMATS, DownloadPrefs.audioFormat(this)),
                        i -> DownloadPrefs.setAudioFormat(this, DownloadPrefs.AUDIO_FORMATS[i])));
        row(R.string.ds_audio_quality, qualityLabel(DownloadPrefs.audioQuality(this)), () ->
                choose(R.string.ds_audio_quality, qualityLabels(),
                        indexOf(DownloadPrefs.AUDIO_QUALITIES, DownloadPrefs.audioQuality(this)),
                        i -> DownloadPrefs.setAudioQuality(this, DownloadPrefs.AUDIO_QUALITIES[i])));
        toggle(R.string.ds_embed_thumbnail, getString(R.string.ds_embed_thumbnail_sum),
                DownloadPrefs.embedThumbnail(this), c -> DownloadPrefs.setEmbedThumbnail(this, c));
        toggle(R.string.ds_embed_metadata, null,
                DownloadPrefs.embedMetadata(this), c -> DownloadPrefs.setEmbedMetadata(this, c));

        // ── Video ──
        section(R.string.ds_section_video);
        row(R.string.ds_video_quality, heightLabel(DownloadPrefs.videoMaxHeight(this)), () ->
                choose(R.string.ds_video_quality, heightLabels(), indexOfInt(DownloadPrefs.VIDEO_HEIGHTS,
                        DownloadPrefs.videoMaxHeight(this)),
                        i -> DownloadPrefs.setVideoMaxHeight(this, DownloadPrefs.VIDEO_HEIGHTS[i])));
        row(R.string.ds_container, DownloadPrefs.container(this).toUpperCase(Locale.ROOT), () ->
                choose(R.string.ds_container, upper(DownloadPrefs.CONTAINERS),
                        indexOf(DownloadPrefs.CONTAINERS, DownloadPrefs.container(this)),
                        i -> DownloadPrefs.setContainer(this, DownloadPrefs.CONTAINERS[i])));
        toggle(R.string.ds_subtitles, null, DownloadPrefs.subtitles(this), c -> DownloadPrefs.setSubtitles(this, c));
        row(R.string.ds_subtitle_langs, DownloadPrefs.subtitleLangs(this), this::editSubtitleLangs);

        // ── General ──
        section(R.string.ds_section_general);
        toggle(R.string.ds_playlist, getString(R.string.ds_playlist_sum),
                DownloadPrefs.playlist(this), c -> DownloadPrefs.setPlaylist(this, c));
        row(R.string.ds_rate_limit, rateLabel(DownloadPrefs.rateLimit(this)), () ->
                choose(R.string.ds_rate_limit, rateLabels(),
                        indexOf(DownloadPrefs.RATE_LIMITS, DownloadPrefs.rateLimit(this)),
                        i -> DownloadPrefs.setRateLimit(this, DownloadPrefs.RATE_LIMITS[i])));
        toggle(R.string.ds_fast, getString(R.string.ds_fast_sum),
                DownloadPrefs.fastDownload(this), c -> DownloadPrefs.setFastDownload(this, c));
        row(R.string.ds_concurrent, String.valueOf(DownloadPrefs.concurrent(this)), () ->
                choose(R.string.ds_concurrent, concurrentLabels(),
                        indexOfInt(DownloadPrefs.CONCURRENT, DownloadPrefs.concurrent(this)),
                        i -> DownloadPrefs.setConcurrent(this, DownloadPrefs.CONCURRENT[i])));

        // ── Motor ──
        section(R.string.ds_section_engine);
        toggle(R.string.ds_nightly, getString(R.string.ds_nightly_sum),
                DownloadPrefs.nightlyUpdates(this), c -> DownloadPrefs.setNightlyUpdates(this, c));
        row(R.string.ds_update, getString(R.string.ds_update_sum), this::updateEngine);

        // La lista se reconstruye al cambiar un valor: hay que volver a colorear las filas.
        DynamicTheme.refresh(content);
    }

    // ── Acciones ──────────────────────────────────────────────────────────────

    private void updateEngine() {
        Toast.makeText(this, R.string.ds_updating, Toast.LENGTH_SHORT).show();
        final boolean nightly = DownloadPrefs.nightlyUpdates(this);
        io.execute(() -> {
            String message;
            try {
                message = getString(R.string.ds_update_done, DownloadEngine.updateYtDlp(getApplicationContext(), nightly));
            } catch (Exception e) {
                message = getString(R.string.ds_update_failed, e.getMessage() != null ? e.getMessage() : e.toString());
            }
            final String text = message;
            runOnUiThread(() -> { if (!isDestroyed()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); });
        });
    }

    private void editSubtitleLangs() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(R.string.ds_subtitle_langs_hint);
        input.setText(DownloadPrefs.subtitleLangs(this));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle(R.string.ds_subtitle_langs)
                .setView(box)
                .setPositiveButton(R.string.ds_save, (d, w) -> {
                    String v = input.getText() != null ? input.getText().toString().trim() : "";
                    if (!v.isEmpty()) DownloadPrefs.setSubtitleLangs(this, v);
                    build();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void choose(int titleRes, String[] labels, int checked, Choice choice) {
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle(titleRes)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    choice.onChosen(which);
                    d.dismiss();
                    build();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ── Etiquetas ─────────────────────────────────────────────────────────────

    private static String[] upper(String[] values) {
        String[] out = new String[values.length];
        for (int i = 0; i < values.length; i++) out[i] = values[i].toUpperCase(Locale.ROOT);
        return out;
    }

    private String qualityLabel(String v) {
        return "0".equals(v) ? getString(R.string.ds_best) : v.replace("K", " kbps");
    }

    private String[] qualityLabels() {
        String[] out = new String[DownloadPrefs.AUDIO_QUALITIES.length];
        for (int i = 0; i < out.length; i++) out[i] = qualityLabel(DownloadPrefs.AUDIO_QUALITIES[i]);
        return out;
    }

    private String heightLabel(int h) { return h == 0 ? getString(R.string.ds_best) : h + "p"; }

    private String[] heightLabels() {
        String[] out = new String[DownloadPrefs.VIDEO_HEIGHTS.length];
        for (int i = 0; i < out.length; i++) out[i] = heightLabel(DownloadPrefs.VIDEO_HEIGHTS[i]);
        return out;
    }

    private String rateLabel(String v) {
        if (v == null || v.isEmpty()) return getString(R.string.ds_unlimited);
        return v.endsWith("M") ? v.replace("M", " MB/s") : v.replace("K", " KB/s");
    }

    private String[] rateLabels() {
        String[] out = new String[DownloadPrefs.RATE_LIMITS.length];
        for (int i = 0; i < out.length; i++) out[i] = rateLabel(DownloadPrefs.RATE_LIMITS[i]);
        return out;
    }

    private static String[] concurrentLabels() {
        String[] out = new String[DownloadPrefs.CONCURRENT.length];
        for (int i = 0; i < out.length; i++) out[i] = String.valueOf(DownloadPrefs.CONCURRENT[i]);
        return out;
    }

    private static int indexOf(String[] values, String v) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
        return 0;
    }

    private static int indexOfInt(int[] values, int v) {
        for (int i = 0; i < values.length; i++) if (values[i] == v) return i;
        return 0;
    }

    // ── Filas ─────────────────────────────────────────────────────────────────

    private void section(int titleRes) {
        TextView tv = new TextView(this);
        tv.setTag("accentText");
        tv.setText(titleRes);
        tv.setTextSize(12f);
        tv.setLetterSpacing(0.12f);
        tv.setTextColor(ThemeColors.get(this, com.google.android.material.R.attr.colorPrimary));
        tv.setPadding(dp(16), dp(20), dp(16), dp(4));
        content.addView(tv);
    }

    private void row(int titleRes, String summary, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackgroundResource(R.drawable.bg_song_card);
        row.setForeground(androidx.core.content.ContextCompat.getDrawable(this, selectableBackground()));
        row.setTag("songCard");
        row.setOnClickListener(v -> onClick.run());
        row.addView(titleView(titleRes));
        row.addView(summaryView(summary));
        content.addView(row, cardParams());
    }

    private void toggle(int titleRes, String summary, boolean checked, Toggle listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        row.setBackgroundResource(R.drawable.bg_song_card);
        row.setTag("songCard");

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(titleView(titleRes));
        if (summary != null) texts.addView(summaryView(summary));
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setTag("switch");
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, isChecked) -> listener.onChanged(isChecked));
        row.addView(sw);
        content.addView(row, cardParams());
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        return params;
    }

    private TextView titleView(int res) {
        TextView tv = new TextView(this);
        tv.setTag("primaryText");
        tv.setText(res);
        tv.setTextSize(16f);
        tv.setTextColor(ThemeColors.get(this, com.google.android.material.R.attr.colorOnSurface));
        return tv;
    }

    private TextView summaryView(String text) {
        TextView tv = new TextView(this);
        tv.setTag("secondaryText");
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(ThemeColors.get(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
        return tv;
    }

    private int selectableBackground() {
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
