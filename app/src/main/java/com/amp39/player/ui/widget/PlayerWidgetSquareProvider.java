package com.amp39.player.ui.widget;

import com.amp39.player.R;

/** Widget cuadrado (2x2) con la carátula a todo el fondo. */
public class PlayerWidgetSquareProvider extends PlayerWidgetProvider {
    @Override protected int layoutRes() { return R.layout.widget_player_square; }
    @Override protected int kind() { return KIND_SQUARE; }
}
