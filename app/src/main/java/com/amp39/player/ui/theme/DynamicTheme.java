package com.amp39.player.ui.theme;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.amp39.player.R;
import com.amp39.player.ui.common.BaseActivity;
import com.amp39.player.ui.main.BottomNavBar;
import com.amp39.player.utils.ThemeColors;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pinta una pantalla con la paleta actual. Cada vista indica en su android:tag qué
 * papel tiene (por ejemplo "card", "primaryText" o "circle onAccentIcon").
 */
public final class DynamicTheme {

    private static final long TRANSITION_MS = 500;

    private final BaseActivity activity;
    private DynamicPalette current;
    private ValueAnimator animator;
    private final List<View> followed = new ArrayList<>();
    /** Durante la transición solo se pintan las pantallas visibles; al final, todas. */
    private boolean animating = false;
    private long lastFramePaint = 0L;
    private final android.graphics.Rect scratchRect = new android.graphics.Rect();
    private static final java.util.HashMap<String, String[]> ROLES = new java.util.HashMap<>();

    private static String[] rolesOf(String tag) {
        String[] r = ROLES.get(tag);
        if (r == null) { r = tag.split(" "); ROLES.put(tag, r); }
        return r;
    }

    public DynamicTheme(BaseActivity activity) {
        this.activity = activity;
        current = themePalette();
    }

    /** Se llama una vez, después de setContentView. */
    public void attach() {
        apply();
        DynamicColorSource.get(activity).getSeed().observe(activity, seed ->
                transitionTo(seed == null ? themePalette() : DynamicPalette.fromSeed(seed)));
    }

    /** Pinta además una vista de otra ventana (p. ej. un panel inferior) mientras exista. */
    void follow(View root) {
        paint(root, false);
        if (followed.contains(root)) return;
        followed.add(root);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { followed.remove(v); }
        });
    }

    DynamicPalette palette() { return current; }

    static BaseActivity activityOf(Context context) {
        while (context instanceof ContextWrapper && !(context instanceof BaseActivity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        return context instanceof BaseActivity ? (BaseActivity) context : null;
    }

    /**
     * Colorea el contenido de una ventana emergente. Se llama antes de cada dibujado,
     * así que solo cambia lo que todavía no tiene el color correcto.
     */
    void paintDialog(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            int target;
            if (view instanceof Button && !(view instanceof CompoundButton)) {
                target = current.accent;
            } else if (view.getId() == android.R.id.message) {
                target = current.textSecondary;
            } else {
                target = current.text;
            }
            if (view.isEnabled() && text.getCurrentTextColor() != target) {
                text.setTextColor(target);
                text.setLinkTextColor(current.accent);
                text.setHintTextColor(current.textSecondary);
            }
            if (view instanceof CheckedTextView) {
                CheckedTextView option = (CheckedTextView) view;
                if (option.getCheckMarkTintList() == null
                        || option.getCheckMarkTintList().getDefaultColor() != current.accent) {
                    option.setCheckMarkTintList(list(current.accent));
                }
            }
            if (view instanceof EditText && (view.getBackgroundTintList() == null
                    || view.getBackgroundTintList().getDefaultColor() != current.accent)) {
                view.setBackgroundTintList(list(current.accent));
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) paintDialog(group.getChildAt(i));
        }
    }

    /** Vuelve a pintar una vista cuyo estado cambió (p. ej. la fila que está sonando). */
    public static void refresh(View view) {
        BaseActivity activity = activityOf(view.getContext());
        if (activity != null) {
            DynamicTheme theme = activity.getDynamicTheme();
            if (theme != null) theme.paint(view, false);
        }
    }

    /** Colores del tema elegido en Ajustes: se usan cuando no hay color de carátula. */
    private DynamicPalette themePalette() {
        int background = color(android.R.attr.colorBackground);
        int variant = color(com.google.android.material.R.attr.colorSurfaceVariant);
        int accent = color(com.google.android.material.R.attr.colorPrimary);
        int card = DynamicPalette.mix(background, variant, 0.55f);
        return new DynamicPalette(
                background,
                card,
                DynamicPalette.mix(card, accent, 0.18f),
                variant,
                color(com.google.android.material.R.attr.colorSecondaryContainer),
                accent,
                color(com.google.android.material.R.attr.colorOnPrimary),
                color(com.google.android.material.R.attr.colorOnSurface),
                color(com.google.android.material.R.attr.colorOnSurfaceVariant));
    }

    private int color(int attr) { return ThemeColors.get(activity, attr); }

    private void transitionTo(DynamicPalette target) {
        if (animator != null) animator.cancel();
        final DynamicPalette start = current;
        if (start.background == target.background && start.accent == target.accent) {
            current = target;
            apply();
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(TRANSITION_MS);
        animating = true;
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            long now = android.os.SystemClock.uptimeMillis();
            // Repintar todo el árbol es caro: durante la transición se hace como máximo ~30
            // veces por segundo; el último cuadro siempre se pinta.
            if (t < 1f && now - lastFramePaint < 33) return;
            lastFramePaint = now;
            current = DynamicPalette.blend(start, target, t);
            apply();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean canceled;
            @Override public void onAnimationCancel(Animator a) { canceled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (canceled) return;          // otra transición toma el relevo
                animating = false;
                current = target;
                apply();                       // pintado completo, también las pantallas fuera de vista
            }
        });
        animator.start();
    }

    @SuppressWarnings("deprecation")
    private void apply() {
        View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        // El contenedor cubre también la zona de las barras del sistema (borde a borde).
        content.setBackgroundColor(current.background);
        activity.getWindow().setStatusBarColor(current.background);
        activity.getWindow().setNavigationBarColor(current.background);
        paint(content, false);
        for (View root : followed) paint(root, false);
    }

    private void paint(View view, boolean insideActive) {
        // Páginas del ViewPager que están fuera de pantalla: se pintan al terminar la transición.
        if (animating && view.getParent() instanceof RecyclerView
                && (view.getVisibility() != View.VISIBLE || !view.getGlobalVisibleRect(scratchRect))) {
            return;
        }
        boolean active = insideActive;
        Object tag = view.getTag();
        if (tag instanceof String) {
            String[] roles = rolesOf((String) tag);
            for (String role : roles) if (role.equals("songCard")) { active = view.isActivated(); break; }
            for (String role : roles) paintRole(view, role, active);
        }
        if (view instanceof RecyclerView) watch((RecyclerView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) paint(group.getChildAt(i), active);
        }
    }

    /** Las filas que se crean o reaparecen después también reciben los colores. */
    private void watch(RecyclerView list) {
        if (list.getTag(R.id.dynamic_theme_listener) != null) return;
        list.setTag(R.id.dynamic_theme_listener, Boolean.TRUE);
        list.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override public void onChildViewAttachedToWindow(View child) { paint(child, false); }
            @Override public void onChildViewDetachedFromWindow(View child) { }
        });
    }

    private void paintRole(View view, String role, boolean active) {
        DynamicPalette p = current;
        switch (role) {
            case "refresh":
                if (view instanceof SwipeRefreshLayout) {
                    SwipeRefreshLayout refresh = (SwipeRefreshLayout) view;
                    refresh.setColorSchemeColors(p.accent);
                    refresh.setProgressBackgroundColorSchemeColor(p.bar);
                }
                break;
            case "navBar":
                if (view instanceof BottomNavBar) {
                    ((BottomNavBar) view).applyColors(p.bar, p.chipActive, p.text, p.textSecondary);
                }
                // La franja de navegación del sistema continúa la barra.
                activity.getWindow().setNavigationBarColor(p.bar);
                break;
            case "bg":
                view.setBackgroundColor(p.background);
                break;
            case "songCard":
                view.setBackgroundTintList(list(active ? p.cardActive : p.card));
                break;
            case "card":
            case "bar":
                if (view instanceof MaterialCardView) {
                    MaterialCardView card = (MaterialCardView) view;
                    int fill = role.equals("bar") ? p.bar : p.card;
                    card.setCardBackgroundColor(fill);
                    card.setStrokeColor(fill);
                }
                break;
            case "primaryText":
                if (view instanceof TextView) {
                    TextView text = (TextView) view;
                    text.setTextColor(active ? p.accent : p.text);
                    text.setHintTextColor(p.textSecondary);
                }
                break;
            case "secondaryText":
                if (view instanceof TextView) ((TextView) view).setTextColor(p.textSecondary);
                break;
            case "accentText":
                if (view instanceof TextView) ((TextView) view).setTextColor(p.accent);
                break;
            case "onAccentText":
                if (view instanceof TextView) ((TextView) view).setTextColor(p.onAccent);
                break;
            case "icon":
                tintImage(view, p.text);
                break;
            case "secondaryIcon":
                tintImage(view, p.textSecondary);
                break;
            case "accentIcon":
                tintImage(view, p.accent);
                break;
            case "onAccentIcon":
                tintImage(view, p.onAccent);
                break;
            case "modeIcon":
                // Botón de dos estados: activado se resalta con fondo y color de acento.
                view.setBackgroundTintList(list(p.chipActive));
                tintImage(view, view.isActivated() ? p.accent : p.textSecondary);
                break;
            case "tile":
                view.setBackgroundTintList(list(p.chipActive));
                break;
            case "sheet":
                view.setBackgroundTintList(list(p.background));
                break;
            case "circle":
                view.setBackgroundTintList(list(p.accent));
                break;
            case "scrim":
                view.setBackgroundTintList(list(p.background));
                break;
            case "progress":
                if (view instanceof ProgressBar) {
                    ((ProgressBar) view).setProgressTintList(list(p.accent));
                }
                break;
            case "slider":
                if (view instanceof Slider) {
                    Slider slider = (Slider) view;
                    slider.setThumbTintList(list(p.accent));
                    slider.setTrackActiveTintList(list(p.accent));
                    slider.setTrackInactiveTintList(list(p.chipActive));
                    slider.setHaloTintList(list((p.accent & 0x00FFFFFF) | 0x33000000));
                }
                break;
            case "accentTitle":
            case "textTitle":
                if (view instanceof MaterialToolbar) {
                    paintToolbar((MaterialToolbar) view,
                            role.equals("accentTitle") ? p.accent : p.text);
                }
                break;
            case "collapsing":
                if (view instanceof CollapsingToolbarLayout) {
                    CollapsingToolbarLayout layout = (CollapsingToolbarLayout) view;
                    layout.setContentScrimColor(p.background);
                    layout.setCollapsedTitleTextColor(p.text);
                }
                break;
            case "chip":
                if (view instanceof Chip) {
                    Chip chip = (Chip) view;
                    chip.setChipBackgroundColor(checkable(p.chipActive, p.card));
                    chip.setTextColor(checkable(p.text, p.textSecondary));
                    chip.setCheckedIconTint(list(p.accent));
                }
                break;
            case "search":
                if (view instanceof TextInputLayout) {
                    TextInputLayout search = (TextInputLayout) view;
                    search.setBoxBackgroundColor(p.card);
                    search.setBoxStrokeColorStateList(new ColorStateList(
                            new int[][]{{android.R.attr.state_focused}, {}},
                            new int[]{p.accent, Color.TRANSPARENT}));
                    search.setStartIconTintList(list(p.textSecondary));
                    search.setEndIconTintList(list(p.textSecondary));
                }
                break;
            case "fab":
                if (view instanceof FloatingActionButton) {
                    view.setBackgroundTintList(list(p.accent));
                    ((FloatingActionButton) view).setImageTintList(list(p.onAccent));
                }
                break;
            case "textButton":
                if (view instanceof MaterialButton) {
                    MaterialButton button = (MaterialButton) view;
                    button.setTextColor(p.accent);
                    button.setIconTint(list(p.accent));
                }
                break;
            case "tonalButton":
                if (view instanceof MaterialButton) {
                    MaterialButton button = (MaterialButton) view;
                    button.setBackgroundTintList(list(p.chipActive));
                    button.setTextColor(p.text);
                    button.setIconTint(list(p.text));
                }
                break;
            case "toggleButton":
                if (view instanceof MaterialButton) {
                    MaterialButton button = (MaterialButton) view;
                    button.setBackgroundTintList(checkable(p.chipActive, Color.TRANSPARENT));
                    button.setStrokeColor(list(p.chipActive));
                    button.setTextColor(checkable(p.accent, p.textSecondary));
                }
                break;
            case "input":
                if (view instanceof TextInputLayout) {
                    TextInputLayout input = (TextInputLayout) view;
                    input.setBoxStrokeColorStateList(new ColorStateList(
                            new int[][]{{android.R.attr.state_focused}, {}},
                            new int[]{p.accent, p.textSecondary}));
                    input.setDefaultHintTextColor(list(p.textSecondary));
                    input.setHintTextColor(list(p.accent));
                }
                break;
            case "indicator":
                if (view instanceof LinearProgressIndicator) {
                    LinearProgressIndicator indicator = (LinearProgressIndicator) view;
                    indicator.setIndicatorColor(p.accent);
                    indicator.setTrackColor(p.chipActive);
                }
                break;
            case "switch":
                if (view instanceof MaterialSwitch) {
                    MaterialSwitch toggle = (MaterialSwitch) view;
                    toggle.setThumbTintList(checkable(p.onAccent, p.textSecondary));
                    toggle.setTrackTintList(checkable(p.accent, p.card));
                    toggle.setTrackDecorationTintList(
                            checkable(Color.TRANSPARENT, p.textSecondary));
                }
                break;
            case "filledButton":
                if (view instanceof MaterialButton) {
                    MaterialButton button = (MaterialButton) view;
                    button.setBackgroundTintList(list(p.accent));
                    button.setTextColor(p.onAccent);
                    button.setIconTint(list(p.onAccent));
                }
                break;
            case "outlinedButton":
                if (view instanceof MaterialButton) {
                    MaterialButton button = (MaterialButton) view;
                    button.setStrokeColor(list(p.accent));
                    button.setTextColor(p.accent);
                    button.setIconTint(list(p.accent));
                }
                break;
            default:
                break;
        }
    }

    private void paintToolbar(MaterialToolbar toolbar, int titleColor) {
        toolbar.setTitleTextColor(titleColor);
        toolbar.setNavigationIconTint(current.accent);
        Drawable overflow = toolbar.getOverflowIcon();
        if (overflow != null) {
            overflow = overflow.mutate();
            overflow.setTint(current.accent);
        }
        Menu menu = toolbar.getMenu();
        for (int i = 0; i < menu.size(); i++) {
            Drawable icon = menu.getItem(i).getIcon();
            if (icon != null) icon.mutate().setTint(current.text);
        }
    }

    private static void tintImage(View view, int color) {
        if (view instanceof ImageView) ((ImageView) view).setImageTintList(list(color));
    }

    private static ColorStateList list(int color) { return ColorStateList.valueOf(color); }

    private static ColorStateList checkable(int checked, int normal) {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{checked, normal});
    }
}
