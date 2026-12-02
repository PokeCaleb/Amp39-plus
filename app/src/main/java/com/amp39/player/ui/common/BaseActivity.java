package com.amp39.player.ui.common;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.amp39.player.utils.PlayerManager;
import com.amp39.player.utils.ThemeManager;

/**
 * Base de todas las pantallas.
 *
 * Al apuntar a Android 15+ (API 35/36) el sistema dibuja la app de borde a borde: el contenido
 * queda DEBAJO de la barra de estado y de navegación. Aquí se aplica un relleno al contenedor
 * raíz con el tamaño de esas barras (y del teclado), de modo que ninguna pantalla tenga que
 * ocuparse de ello individualmente.
 */
public abstract class BaseActivity extends AppCompatActivity {

    /** Tema con el que se creó esta pantalla (para detectar si cambió mientras estaba atrás). */
    private String appliedThemeKey;

    private com.amp39.player.ui.theme.DynamicTheme dynamicTheme;

    /** Todas las pantallas cambian de color según la carátula, salvo que indiquen lo contrario. */
    protected boolean usesDynamicColors() { return true; }

    public com.amp39.player.ui.theme.DynamicTheme getDynamicTheme() { return dynamicTheme; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // El tema debe fijarse ANTES de super.onCreate() y de inflar el layout.
        ThemeManager.apply(this);
        appliedThemeKey = ThemeManager.getKey(this);
        super.onCreate(savedInstanceState);
        // Cualquier pantalla puede ser la primera si Android recrea el proceso.
        PlayerManager.getInstance().connect(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Si se cambió el tema desde otra pantalla, esta se recrea para recolorearse.
        if (appliedThemeKey != null && !appliedThemeKey.equals(ThemeManager.getKey(this))) {
            recreate();
        }
    }

    @Override
    public void setContentView(@LayoutRes int layoutResID) {
        super.setContentView(layoutResID);
        onContentReady();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        onContentReady();
    }

    @Override
    public void setContentView(View view, ViewGroup.LayoutParams params) {
        super.setContentView(view, params);
        onContentReady();
    }

    private void onContentReady() {
        applyWindowInsets();
        if (usesDynamicColors() && dynamicTheme == null) {
            dynamicTheme = new com.amp39.player.ui.theme.DynamicTheme(this);
            dynamicTheme.attach();
        }
    }

    /** Reparte el espacio de las barras del sistema y del teclado. */
    protected void onApplyInsets(View content, Insets bars, Insets ime) {
        content.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
    }

    private void applyWindowInsets() {
        final View content = findViewById(android.R.id.content);
        if (content == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            onApplyInsets(v, bars, ime);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
    }
}
