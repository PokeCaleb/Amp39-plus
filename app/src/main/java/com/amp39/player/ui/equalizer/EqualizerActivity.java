package com.amp39.player.ui.equalizer;

import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.amp39.player.R;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.theme.DynamicTheme;
import com.amp39.player.utils.EqualizerManager;
import com.amp39.player.utils.ThemeColors;
import java.util.Locale;

/**
 * Ecualizador de bandas, preajustes y refuerzo de graves. La interfaz se arma por código porque
 * el número de bandas depende del dispositivo (normalmente 5).
 */
public class EqualizerActivity extends BaseActivity {

    private final EqualizerManager mgr = EqualizerManager.getInstance();
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mgr.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setTag("bg");

        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.eq_title);
        toolbar.setTag("textTitle");
        toolbar.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(toolbar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(8), dp(12), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        build();
    }

    /** Reconstruye todos los controles con el estado actual (también tras cambiar de preajuste). */
    private void build() {
        content.removeAllViews();

        if (!mgr.isAvailable()) {
            content.addView(label(getString(R.string.eq_unavailable), 14f, false, dp(24)));
            DynamicTheme.refresh(content);
            return;
        }

        // ── Activar ──
        MaterialSwitch sw = new MaterialSwitch(this);
        sw.setText(R.string.eq_enable);
        sw.setTag("primaryText switch");
        sw.setChecked(mgr.isEnabled());
        sw.setOnCheckedChangeListener((CompoundButton b, boolean checked) -> mgr.setEnabled(checked));
        card(dp(4)).addView(sw, matchWrap(0));

        // ── Preajuste ──
        MaterialButton presetBtn = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        presetBtn.setAllCaps(false);
        presetBtn.setTag("tonalButton");
        int current = mgr.getCurrentPreset();
        String presetName = current >= 0 && current < mgr.getPresetCount()
                ? mgr.getPresetName(current) : getString(R.string.eq_preset_custom);
        presetBtn.setText(getString(R.string.eq_preset, presetName));
        presetBtn.setOnClickListener(v -> showPresets());
        content.addView(presetBtn, matchWrap(dp(12)));

        // ── Bandas ──
        LinearLayout bands = card(dp(12));
        final float min = mgr.getMinLevel() / 100f;
        final float max = mgr.getMaxLevel() / 100f;
        for (int i = 0; i < mgr.getBandCount(); i++) {
            final int band = i;
            final TextView title = label("", 13f, false, dp(14));
            title.setText(bandTitle(band));
            bands.addView(title);

            Slider slider = new Slider(this);
            slider.setTag("slider");
            slider.setValueFrom(min);
            slider.setValueTo(max);
            slider.setValue(clamp(mgr.getBandLevel(band) / 100f, min, max));
            slider.addOnChangeListener((s, value, fromUser) -> {
                if (!fromUser) return;
                mgr.setBandLevel(band, Math.round(value * 100f));
                title.setText(bandTitle(band));
            });
            bands.addView(slider, matchWrap(0));
        }

        // ── Graves ──
        if (mgr.isBassSupported()) {
            LinearLayout bassCard = card(dp(12));
            bassCard.addView(label(getString(R.string.eq_bass), 13f, true, dp(6)));
            Slider bass = new Slider(this);
            bass.setTag("slider");
            bass.setValueFrom(0f);
            bass.setValueTo(1000f);
            bass.setValue(clamp(mgr.getBassStrength(), 0f, 1000f));
            bass.addOnChangeListener((s, value, fromUser) -> {
                if (fromUser) mgr.setBassStrength(Math.round(value));
            });
            bassCard.addView(bass, matchWrap(0));
        }

        // ── Restablecer ──
        MaterialButton reset = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        reset.setAllCaps(false);
        reset.setTag("outlinedButton");
        reset.setText(R.string.eq_reset);
        reset.setOnClickListener(v -> { mgr.reset(); build(); });
        content.addView(reset, matchWrap(dp(20)));
        DynamicTheme.refresh(content);
    }

    private void showPresets() {
        int n = mgr.getPresetCount();
        if (n == 0) return;
        String[] names = new String[n];
        for (int i = 0; i < n; i++) names[i] = mgr.getPresetName(i);
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle(R.string.eq_choose_preset)
                .setItems(names, (d, which) -> { mgr.usePreset(which); build(); })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private String bandTitle(int band) {
        int hz = mgr.getCenterFreqHz(band);
        String freq = hz >= 1000
                ? String.format(Locale.getDefault(), "%.1f kHz", hz / 1000f)
                : hz + " Hz";
        return freq + "   ·   " + String.format(Locale.getDefault(), "%+.1f dB", mgr.getBandLevel(band) / 100f);
    }

    // ── Utilidades de interfaz ────────────────────────────────────────────────

    private TextView label(String text, float sp, boolean bold, int topMargin) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTag("primaryText");
        tv.setTextSize(sp);
        tv.setTextColor(ThemeColors.get(this, com.google.android.material.R.attr.colorOnSurface));
        if (bold) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setLayoutParams(matchWrap(topMargin));
        return tv;
    }

    /** Añade una tarjeta redondeada que agrupa controles relacionados. */
    private LinearLayout card(int topMargin) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.setBackgroundResource(R.drawable.bg_song_card);
        box.setTag("songCard");
        content.addView(box, matchWrap(topMargin));
        return box;
    }

    private LinearLayout.LayoutParams matchWrap(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        return lp;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
