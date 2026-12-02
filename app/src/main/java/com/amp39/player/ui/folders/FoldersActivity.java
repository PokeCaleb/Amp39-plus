package com.amp39.player.ui.folders;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.amp39.player.R;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.utils.FolderPrefs;
import com.amp39.player.utils.FolderPrefs.Kind;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.EnumMap;
import java.util.Map;

/** Ajustes → Carpetas: la carpeta de tu música y las de descargas (música y video). */
public class FoldersActivity extends BaseActivity {

    private static final String STATE_KIND = "pending_kind";

    private final Map<Kind, View> cards = new EnumMap<>(Kind.class);
    private Kind pendingKind;

    private final ActivityResultLauncher<Uri> picker =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::onFolderPicked);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            int ord = savedInstanceState.getInt(STATE_KIND, -1);
            if (ord >= 0 && ord < Kind.values().length) pendingKind = Kind.values()[ord];
        }
        setContentView(R.layout.activity_folders);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        LinearLayout container = findViewById(R.id.folders_container);
        addCard(container, Kind.LIBRARY, R.drawable.ic_music_note,
                R.string.folder_library_title, R.string.folder_library_desc);
        if (com.amp39.player.Features.DOWNLOADS) {
            addCard(container, Kind.MUSIC_DOWNLOADS, R.drawable.ic_download,
                    R.string.folder_music_title, R.string.folder_music_desc);
            addCard(container, Kind.VIDEO_DOWNLOADS, R.drawable.ic_video,
                    R.string.folder_video_title, R.string.folder_video_desc);
        } else {
            ((TextView) findViewById(R.id.folders_intro)).setText(R.string.folders_intro_play);
        }
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingKind != null) outState.putInt(STATE_KIND, pendingKind.ordinal());
    }

    private void addCard(LinearLayout container, Kind kind, int icon, int title, int desc) {
        View card = getLayoutInflater().inflate(R.layout.item_folder_card, container, false);
        ((ImageView) card.findViewById(R.id.folder_icon)).setImageResource(icon);
        ((TextView) card.findViewById(R.id.folder_title)).setText(title);
        ((TextView) card.findViewById(R.id.folder_desc)).setText(desc);
        card.findViewById(R.id.btn_choose).setOnClickListener(v -> {
            pendingKind = kind;
            picker.launch(null);
        });
        card.findViewById(R.id.btn_use_library).setOnClickListener(v -> {
            FolderPrefs.copy(this, kind, Kind.LIBRARY);
            refresh();
        });
        container.addView(card);
        cards.put(kind, card);
    }

    private void onFolderPicked(Uri uri) {
        if (uri == null || pendingKind == null) return;
        final Kind kind = pendingKind;
        if (kind == Kind.VIDEO_DOWNLOADS) {
            String u = uri.toString();
            if (u.equals(FolderPrefs.getUri(this, Kind.LIBRARY))
                    || u.equals(FolderPrefs.getUri(this, Kind.MUSIC_DOWNLOADS))) {
                // Videos y canciones en la misma carpeta se mezclan: se avisa antes de aceptar.
                new com.amp39.player.ui.theme.DynamicDialogBuilder(this)
                        .setTitle(R.string.folder_confirm_video_title)
                        .setMessage(R.string.folder_confirm_video_msg)
                        .setPositiveButton(R.string.folder_confirm_use_anyway, (d, w) -> {
                            FolderPrefs.set(this, kind, uri);
                            refresh();
                        })
                        .setNegativeButton(R.string.folder_confirm_choose_other, (d, w) -> picker.launch(null))
                        .show();
                return;
            }
        }
        FolderPrefs.set(this, kind, uri);
        refresh();
    }

    /** Actualiza el texto de cada tarjeta, los consejos y los avisos. */
    private void refresh() {
        for (Map.Entry<Kind, View> e : cards.entrySet()) {
            Kind kind = e.getKey();
            View card = e.getValue();
            String name = FolderPrefs.getName(this, kind);

            ((TextView) card.findViewById(R.id.folder_current)).setText(name != null
                    ? getString(R.string.folder_current, name) : getString(R.string.folder_none));
            ((MaterialButton) card.findViewById(R.id.btn_choose))
                    .setText(name != null ? R.string.folder_change : R.string.folder_choose);

            TextView tip = card.findViewById(R.id.folder_tip);
            TextView warn = card.findViewById(R.id.folder_warn);
            View useLibrary = card.findViewById(R.id.btn_use_library);
            tip.setVisibility(View.GONE);
            warn.setVisibility(View.GONE);
            useLibrary.setVisibility(View.GONE);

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
    }
}
