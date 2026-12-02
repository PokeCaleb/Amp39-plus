package com.amp39.player.ui.onboarding;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.amp39.player.Features;
import com.amp39.player.R;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.main.MainActivity;
import com.amp39.player.utils.FolderPrefs;
import com.amp39.player.utils.FolderPrefs.Kind;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

/**
 * Tutorial de primer inicio, ANTES de mostrar la app: explica para qué sirve cada carpeta y deja
 * elegirlas. Se puede omitir en cualquier momento (se muestra dónde encontrar las carpetas en
 * Ajustes). Al terminar u omitir, la app arranca de forma normal.
 */
public class OnboardingActivity extends BaseActivity {

    private static final String STATE_STEP = "step";

    private static final int STEP_WELCOME = 0, STEP_EXPLAIN = 1, STEP_LIBRARY = 2,
            STEP_MUSIC = 3, STEP_VIDEO = 4, STEP_DONE = 5, STEP_COUNT = 6;

    private static final int[] TITLES = {R.string.ob_welcome_title, R.string.ob_explain_title,
            R.string.ob_library_title, R.string.ob_music_title, R.string.ob_video_title, R.string.ob_done_title};
    private static final int[] BODIES = {R.string.ob_welcome_body, R.string.ob_explain_body,
            R.string.ob_library_body, R.string.ob_music_body, R.string.ob_video_body, R.string.ob_done_body};
    private static final int[] ICONS = {0, R.drawable.ic_folder, R.drawable.ic_music_note,
            R.drawable.ic_download, R.drawable.ic_video, R.drawable.ic_check};

    /** Pasos de cada variante: la que no descarga solo pide la carpeta de música. */
    private static final int[] STEPS_FULL = {STEP_WELCOME, STEP_EXPLAIN, STEP_LIBRARY, STEP_MUSIC, STEP_VIDEO, STEP_DONE};
    private static final int[] STEPS_PLAY = {STEP_WELCOME, STEP_LIBRARY, STEP_DONE};
    private final int[] steps = Features.DOWNLOADS ? STEPS_FULL : STEPS_PLAY;

    private int step = 0;   // posición dentro de "steps"

    /** Identificador del paso actual (STEP_*). */
    private int current() { return steps[step]; }

    private ViewGroup root;
    private View logo, iconCircle, extra, whereCard, useLibrary;
    private ImageView icon;
    private TextView title, body, folderStatus, tip, warn;
    private MaterialButton choose, next, back, skip;
    private LinearProgressIndicator progress;

    private final ActivityResultLauncher<Uri> picker =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::onFolderPicked);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) step = savedInstanceState.getInt(STATE_STEP, 0);
        setContentView(R.layout.activity_onboarding);

        root = findViewById(R.id.ob_root);
        logo = findViewById(R.id.ob_logo);
        iconCircle = findViewById(R.id.ob_icon_circle);
        icon = findViewById(R.id.ob_icon);
        title = findViewById(R.id.ob_title);
        body = findViewById(R.id.ob_body);
        extra = findViewById(R.id.ob_extra);
        whereCard = findViewById(R.id.ob_where_card);
        folderStatus = findViewById(R.id.ob_folder_status);
        choose = findViewById(R.id.ob_choose);
        useLibrary = findViewById(R.id.ob_use_library);
        tip = findViewById(R.id.ob_tip);
        warn = findViewById(R.id.ob_warn);
        progress = findViewById(R.id.ob_progress);
        next = findViewById(R.id.btn_next);
        back = findViewById(R.id.btn_back);
        skip = findViewById(R.id.btn_skip);

        progress.setMax(steps.length - 1);

        skip.setOnClickListener(v -> confirmSkip());
        back.setOnClickListener(v -> goTo(step - 1));
        next.setOnClickListener(v -> {
            if (current() == STEP_DONE) finishOnboarding();
            else goTo(step + 1);
        });
        choose.setOnClickListener(v -> picker.launch(null));
        useLibrary.setOnClickListener(v -> {
            FolderPrefs.copy(this, Kind.MUSIC_DOWNLOADS, Kind.LIBRARY);
            render(false);
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (step > STEP_WELCOME) goTo(step - 1);
                else { setEnabled(false); getOnBackPressedDispatcher().onBackPressed(); }
            }
        });
        render(false);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_STEP, step);
    }

    private void goTo(int newStep) {
        if (newStep < 0 || newStep >= steps.length) return;
        step = newStep;
        render(true);
    }

    /** Qué carpeta se elige en este paso (null si el paso no elige carpeta). */
    private Kind kindForStep() {
        switch (current()) {
            case STEP_LIBRARY: return Kind.LIBRARY;
            case STEP_MUSIC:   return Kind.MUSIC_DOWNLOADS;
            case STEP_VIDEO:   return Kind.VIDEO_DOWNLOADS;
            default:           return null;
        }
    }

    private void render(boolean animate) {
        if (animate) TransitionManager.beginDelayedTransition(root);

        final int s = current();
        boolean welcome = s == STEP_WELCOME;
        logo.setVisibility(welcome ? View.VISIBLE : View.GONE);
        iconCircle.setVisibility(welcome ? View.GONE : View.VISIBLE);
        if (!welcome) icon.setImageResource(ICONS[s]);
        title.setText(TITLES[s]);
        body.setText(BODIES[s]);
        if (!Features.DOWNLOADS) {
            if (s == STEP_WELCOME) body.setText(R.string.ob_welcome_body_play);
            if (s == STEP_DONE) body.setText(R.string.ob_done_body_play);
        }

        Kind kind = kindForStep();
        extra.setVisibility(kind != null ? View.VISIBLE : View.GONE);
        whereCard.setVisibility(s == STEP_DONE ? View.VISIBLE : View.GONE);
        tip.setVisibility(View.GONE);
        warn.setVisibility(View.GONE);
        useLibrary.setVisibility(View.GONE);

        if (kind != null) {
            String name = FolderPrefs.getName(this, kind);
            folderStatus.setText(name != null ? getString(R.string.folder_current, name)
                    : getString(R.string.folder_none));
            choose.setText(name != null ? R.string.folder_change : R.string.folder_choose);

            boolean libraryChosen = FolderPrefs.isSet(this, Kind.LIBRARY);
            if (kind == Kind.MUSIC_DOWNLOADS) {
                tip.setText(R.string.folder_tip_music);
                tip.setVisibility(View.VISIBLE);
                boolean same = FolderPrefs.isSame(this, kind, Kind.LIBRARY);
                if (libraryChosen && !same) useLibrary.setVisibility(View.VISIBLE);
                if (name != null && libraryChosen && !same) {
                    warn.setText(R.string.folder_warn_music_diff);
                    warn.setVisibility(View.VISIBLE);
                }
            } else if (kind == Kind.VIDEO_DOWNLOADS) {
                tip.setText(R.string.folder_tip_video);
                tip.setVisibility(View.VISIBLE);
                if (name != null && (FolderPrefs.isSame(this, kind, Kind.LIBRARY)
                        || FolderPrefs.isSame(this, kind, Kind.MUSIC_DOWNLOADS))) {
                    warn.setText(R.string.folder_warn_video_same);
                    warn.setVisibility(View.VISIBLE);
                }
            }
        }

        back.setVisibility(step > STEP_WELCOME ? View.VISIBLE : View.INVISIBLE);
        skip.setVisibility(s != STEP_DONE ? View.VISIBLE : View.INVISIBLE);
        if (s == STEP_DONE) next.setText(R.string.ob_start);
        else if (kind != null && !FolderPrefs.isSet(this, kind)) next.setText(R.string.ob_later);
        else next.setText(R.string.ob_next);
        progress.setProgressCompat(step, animate);
    }

    private void onFolderPicked(Uri uri) {
        Kind kind = kindForStep();
        if (uri == null || kind == null) return;
        if (kind == Kind.VIDEO_DOWNLOADS) {
            String u = uri.toString();
            if (u.equals(FolderPrefs.getUri(this, Kind.LIBRARY))
                    || u.equals(FolderPrefs.getUri(this, Kind.MUSIC_DOWNLOADS))) {
                new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                        .setTitle(R.string.folder_confirm_video_title)
                        .setMessage(R.string.folder_confirm_video_msg)
                        .setPositiveButton(R.string.folder_confirm_use_anyway, (d, w) -> {
                            FolderPrefs.set(this, kind, uri);
                            render(false);
                        })
                        .setNegativeButton(R.string.folder_confirm_choose_other, (d, w) -> picker.launch(null))
                        .show();
                return;
            }
        }
        FolderPrefs.set(this, kind, uri);
        render(false);
    }

    /** Antes de salir se explica dónde volver a encontrar las carpetas. */
    private void confirmSkip() {
        new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                .setTitle(R.string.ob_skip_title)
                .setMessage(R.string.ob_skip_msg)
                .setPositiveButton(R.string.ob_skip_confirm, (d, w) -> finishOnboarding())
                .setNegativeButton(R.string.ob_skip_continue, null)
                .show();
    }

    private void finishOnboarding() {
        FolderPrefs.setOnboardingDone(this, true);
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
