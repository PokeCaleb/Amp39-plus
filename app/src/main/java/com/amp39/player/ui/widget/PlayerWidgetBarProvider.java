package com.amp39.player.ui.widget;

import com.amp39.player.R;

/** Widget en forma de barra delgada (4x1). Comparte toda la lógica con la tarjeta. */
public class PlayerWidgetBarProvider extends PlayerWidgetProvider {
    @Override protected int layoutRes() { return R.layout.widget_player_bar; }
    @Override protected int kind() { return KIND_BAR; }
}
