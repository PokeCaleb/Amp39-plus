package com.amp39.player.ui.main;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.amp39.player.utils.ThemeColors;

import java.util.ArrayList;
import java.util.List;

/**
 * Barra inferior propia (la de Material admite como máximo cinco destinos y aquí hay seis).
 * El destino activo lleva una pastilla detrás del icono y su nombre debajo.
 */
public class BottomNavBar extends LinearLayout {

    public interface Listener { void onDestination(int position); }

    private static final class Item {
        LinearLayout root;
        FrameLayout pill;
        ImageView icon;
        TextView label;
    }

    private final List<Item> items = new ArrayList<>();
    private Listener listener;
    private int selected = 0;
    private int pillColor;
    private int selectedColor;
    private int normalColor;

    public BottomNavBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        int background = ThemeColors.get(context, com.google.android.material.R.attr.colorSurfaceVariant);
        setBackgroundColor(background);
        pillColor = ThemeColors.get(context, com.google.android.material.R.attr.colorSecondaryContainer);
        selectedColor = ThemeColors.get(context, com.google.android.material.R.attr.colorOnSurface);
        normalColor = ThemeColors.get(context, com.google.android.material.R.attr.colorOnSurfaceVariant);
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public void addDestination(int iconRes, CharSequence title) {
        Context context = getContext();
        final int position = items.size();
        Item item = new Item();

        item.root = new LinearLayout(context);
        item.root.setOrientation(VERTICAL);
        item.root.setGravity(Gravity.CENTER);
        item.root.setContentDescription(title);
        item.root.setClickable(true);
        item.root.setFocusable(true);
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        item.root.setBackgroundResource(ripple.resourceId);
        item.root.setOnClickListener(v -> {
            if (listener != null) listener.onDestination(position);
        });

        item.pill = new FrameLayout(context);
        item.icon = new ImageView(context);
        item.icon.setImageResource(iconRes);
        item.pill.addView(item.icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        item.root.addView(item.pill, new LayoutParams(dp(52), dp(32)));

        item.label = new TextView(context);
        item.label.setText(title);
        item.label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        item.label.setTypeface(Typeface.DEFAULT_BOLD);
        item.label.setMaxLines(1);
        item.label.setGravity(Gravity.CENTER);
        LayoutParams labelParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(2);
        item.root.addView(item.label, labelParams);

        addView(item.root, new LayoutParams(0, dp(64), 1f));
        items.add(item);
        paintItem(position);
    }

    public void select(int position) {
        if (position < 0 || position >= items.size()) return;
        boolean changed = position != selected;
        selected = position;
        for (int i = 0; i < items.size(); i++) paintItem(i);
        if (changed) {
            View pill = items.get(position).pill;
            pill.animate().cancel();
            pill.setScaleX(0.6f);
            pill.animate().scaleX(1f).setDuration(220).start();
        }
    }

    /** Colores de la carátula actual (los aplica DynamicTheme). */
    public void applyColors(int background, int pill, int selectedText, int normalText) {
        setBackgroundColor(background);
        pillColor = pill;
        selectedColor = selectedText;
        normalColor = normalText;
        for (int i = 0; i < items.size(); i++) paintItem(i);
    }

    private void paintItem(int position) {
        Item item = items.get(position);
        boolean active = position == selected;
        if (active) {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(pillColor);
            shape.setCornerRadius(dp(16));
            item.pill.setBackground(shape);
        } else {
            item.pill.setBackground(null);
        }
        item.root.setSelected(active);
        item.icon.setImageTintList(ColorStateList.valueOf(active ? selectedColor : normalColor));
        item.label.setTextColor(selectedColor);
        item.label.setVisibility(active ? VISIBLE : GONE);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
