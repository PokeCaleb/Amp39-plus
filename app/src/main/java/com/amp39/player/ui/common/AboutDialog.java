package com.amp39.player.ui.common;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.amp39.player.R;

/** "Acerca de" con la versión y los avisos de licencias de código abierto. */
public final class AboutDialog {

    private AboutDialog() {}

    public static void show(Context ctx) {
        String version = "";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            version = pi.versionName != null ? pi.versionName : "";
        } catch (Exception ignored) {}

        TextView tv = new TextView(ctx);
        tv.setText(ctx.getString(R.string.about_body, ctx.getString(R.string.app_name), version)
                + ctx.getString(R.string.about_extra));
        tv.setTextSize(13f);
        tv.setLineSpacing(0f, 1.15f);
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, 0);
        Linkify.addLinks(tv, Linkify.WEB_URLS);
        tv.setMovementMethod(LinkMovementMethod.getInstance());

        // Logo de la app arriba del texto.
        ImageView logo = new ImageView(ctx);
        logo.setImageResource(R.drawable.logo_amp39);
        logo.setContentDescription(ctx.getString(R.string.app_name));
        int size = (int) (88 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        lp.topMargin = pad / 2;

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(logo, lp);
        box.addView(tv);

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box);

        new com.amp39.player.ui.theme.DynamicDialogBuilder(ctx)
                .setTitle(R.string.about_title)
                .setView(scroll)
                .setPositiveButton(R.string.about_close, null)
                .show();
    }
}
