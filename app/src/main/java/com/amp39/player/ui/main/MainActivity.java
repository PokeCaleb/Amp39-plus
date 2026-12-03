package com.amp39.player.ui.main;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.amp39.player.Features;
import com.amp39.player.R;
import com.amp39.player.databinding.ActivityMainBinding;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.common.CoverLoader;
import com.amp39.player.ui.favorites.FavoritesFragment;
import com.amp39.player.ui.home.HomeFragment;
import com.amp39.player.ui.player.PlayerActivity;
import com.amp39.player.ui.playlists.PlaylistsFragment;
import com.amp39.player.ui.settings.SettingsFragment;
import com.amp39.player.ui.songs.SongsFragment;
import com.amp39.player.utils.ActivityTransitions;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.ViewAnimUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Pantalla principal: las secciones (que se deslizan de lado), el reproductor pequeño y la
 * barra de navegación.
 */
public class MainActivity extends BaseActivity {

    public static final String PREFS           = "amp39_prefs";
    public static final String KEY_FOLDER_URI  = "folder_uri";
    public static final String KEY_FOLDER_NAME = "folder_name";
    /** Abre directamente la sección Ajustes (se usa al cambiar de tema). */
    public static final String EXTRA_OPEN_SETTINGS = "open_settings";

    private static final class Destination {
        final int icon;
        final int title;
        final Supplier<Fragment> screen;

        Destination(int icon, int title, Supplier<Fragment> screen) {
            this.icon = icon;
            this.title = title;
            this.screen = screen;
        }
    }

    private ActivityMainBinding binding;
    private OnBackPressedCallback backToHome;

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {});

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Primer inicio: antes de mostrar la app se pasa por el tutorial de carpetas.
        if (!com.amp39.player.utils.FolderPrefs.isOnboardingDone(this)) {
            startActivity(new Intent(this, com.amp39.player.ui.onboarding.OnboardingActivity.class));
            finish();
            return;
        }
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        PlayerManager.getInstance().connect(this);
        setupNavigation();
        if (savedInstanceState == null
                && getIntent().getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            // Ajustes es siempre el último destino.
            int settings = binding.pager.getAdapter().getItemCount() - 1;
            binding.pager.setCurrentItem(settings, false);
            binding.navBar.select(settings);
        }
        setupMiniPlayer();
        requestNotificationPermissionIfNeeded();
    }

    private List<Destination> destinations() {
        List<Destination> list = new ArrayList<>();
        list.add(new Destination(R.drawable.ic_home, R.string.nav_home, HomeFragment::new));
        list.add(new Destination(R.drawable.ic_music_note, R.string.nav_songs, SongsFragment::new));
        list.add(new Destination(R.drawable.ic_playlist, R.string.nav_playlists, PlaylistsFragment::new));
        list.add(new Destination(R.drawable.ic_heart_outline, R.string.nav_favorites, FavoritesFragment::new));
        // La variante de Google Play no incluye descargas.
        if (Features.DOWNLOADS) {
            list.add(new Destination(R.drawable.ic_download, R.string.nav_downloads,
                    Features::newDownloadsSection));
        }
        list.add(new Destination(R.drawable.ic_settings, R.string.nav_settings, SettingsFragment::new));
        return list;
    }

    private void setupNavigation() {
        final List<Destination> list = destinations();
        binding.pager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) { return list.get(position).screen.get(); }

            @Override
            public int getItemCount() { return list.size(); }
        });
        // Al arrancar solo se crea la vecina; el resto se crea después (ver growOffscreenLimit).
        binding.pager.setOffscreenPageLimit(1);
        growOffscreenLimit(list.size());

        for (Destination d : list) binding.navBar.addDestination(d.icon, getString(d.title));
        // El desplazamiento lateral va hacia el lado del destino elegido.
        binding.navBar.setListener(position -> binding.pager.setCurrentItem(position, true));

        // Atrás desde otra sección vuelve primero a Inicio.
        backToHome = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() { binding.pager.setCurrentItem(0, true); }
        };
        getOnBackPressedDispatcher().addCallback(this, backToHome);

        binding.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                binding.navBar.select(position);
                backToHome.setEnabled(position != 0);
                hideKeyboard();
            }
        });
    }

    /** Si Android reconstruye la pantalla, la barra debe marcar la sección recuperada. */
    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        if (binding == null) return;
        binding.pager.post(() -> {
            if (binding == null) return;
            int current = binding.pager.getCurrentItem();
            binding.navBar.select(current);
            if (backToHome != null) backToHome.setEnabled(current != 0);
        });
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        focused.clearFocus();
    }

    /** La barra llega hasta el borde inferior y se oculta mientras el teclado está abierto. */
    @Override
    protected void onApplyInsets(View content, Insets bars, Insets ime) {
        boolean keyboard = ime.bottom > 0;
        content.setPadding(bars.left, bars.top, bars.right, keyboard ? ime.bottom : 0);
        View navBar = content.findViewById(R.id.navBar);
        if (navBar != null) {
            navBar.setPadding(0, 0, 0, bars.bottom);
            navBar.setVisibility(keyboard ? View.GONE : View.VISIBLE);
        }
    }

    /** Android 13+: sin este permiso la notificación de reproducción puede no mostrarse. */
    private void requestNotificationPermissionIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && androidx.core.content.ContextCompat.checkSelfPermission(this,
                        android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void setupMiniPlayer() {
        PlayerManager pm = PlayerManager.getInstance();
        pm.getCurrentSong().observe(this, song -> {
            if (song == null) {
                ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, false);
                return;
            }
            ViewAnimUtils.animateMiniPlayerVisibility(binding.miniPlayer, true);
            binding.tvMiniTitle.setText(song.getDisplayTitle());
            binding.tvMiniArtist.setText(song.getArtist());
            CoverLoader.loadKeepingCurrent(binding.ivMiniCover, song);
        });
        pm.getIsPlaying().observe(this, playing ->
                binding.btnMiniPlayPause.setImageResource(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play));
        // Si cambia la carátula de la canción actual desde una lista, se actualiza aquí.
        com.amp39.player.utils.CoverSignatureManager.getInstance(this).getInvalidationEvent()
                .observe(this, id -> {
                    com.amp39.player.data.model.Song current = pm.getCurrentSongValue();
                    if (id != null && current != null && current.getId() == id) {
                        CoverLoader.loadKeepingCurrent(binding.ivMiniCover, current);
                    }
                });

        com.amp39.player.ui.common.MiniPlayerSwipe.attach(binding.miniPlayer, () -> {
            if (pm.getCurrentSongValue() != null) {
                startActivity(new Intent(this, PlayerActivity.class));
                ActivityTransitions.forward(this);
            }
        }, binding.ivMiniCover, binding.tvMiniTitle, binding.tvMiniArtist);
        binding.btnMiniPlayPause.setOnClickListener(v -> {
            ViewAnimUtils.pulse(v);
            pm.togglePlayPause();
        });
        binding.btnMiniNext.setOnClickListener(v -> {
            ViewAnimUtils.pulse(v);
            pm.playNext();
        });
        binding.btnMiniPrevious.setOnClickListener(v -> {
            ViewAnimUtils.pulse(v);
            pm.playPrevious();
        });
    }

    private final android.os.Handler miniProgressHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable miniProgressRunnable = new Runnable() {
        @Override public void run() {
            if (binding != null && binding.miniPlayer.getVisibility() == View.VISIBLE) {
                long dur = PlayerManager.getInstance().getDuration();
                long pos = PlayerManager.getInstance().getPositionMs();
                if (dur > 0) binding.miniPlayerProgress.setProgress((int) ((pos * 1000L) / dur));
            }
            miniProgressHandler.postDelayed(this, 500);
        }
    };

    // El sondeo del progreso solo corre mientras la pantalla es visible (onStart..onStop).
    @Override
    protected void onStart() {
        super.onStart();
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        miniProgressHandler.post(miniProgressRunnable);
    }

    @Override
    protected void onStop() {
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        miniProgressHandler.removeCallbacks(miniProgressRunnable);
        super.onDestroy();
        binding = null;
    }

    /**
     * Las demás secciones se crean poco a poco, ya con el inicio dibujado y sin tocar la
     * pantalla: así el inicio aparece rápido y después cambiar de sección es instantáneo
     * (todas están ya creadas), en lugar de construir cada una en medio de la animación.
     */
    private void growOffscreenLimit(int pages) {
        final int[] limit = {1};
        final Runnable[] step = new Runnable[1];
        step[0] = () -> {
            if (isFinishing() || isDestroyed() || binding == null) return;
            if (limit[0] >= pages - 1) return;
            limit[0]++;
            binding.pager.setOffscreenPageLimit(limit[0]);
            binding.pager.postDelayed(step[0], 450);
        };
        binding.pager.postDelayed(step[0], 900);
    }
}
