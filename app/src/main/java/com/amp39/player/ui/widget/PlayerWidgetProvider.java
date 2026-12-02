package com.amp39.player.ui.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.KeyEvent;
import android.widget.RemoteViews;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.service.MusicService;
import com.amp39.player.ui.main.MainActivity;
import java.io.File;

/**
 * Widget de pantalla de inicio: carátula, título, artista y controles (anterior, reproducir/pausa,
 * siguiente). Los botones envían teclas multimedia al servicio de música, que ya las entiende
 * (las mismas que usan los audífonos o la notificación).
 *
 * El estado se guarda en preferencias para que el widget siga mostrando la última canción
 * aunque la app no esté abierta.
 */
public class PlayerWidgetProvider extends AppWidgetProvider {

    private static final String PREFS = "widget_state";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_COVER = "cover";
    private static final String KEY_PLAYING = "playing";
    private static final int MAX_COVER_PX = 256;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        updateAll(context);
    }

    /** La llama el reproductor cuando cambia la canción o el estado de reproducción. */
    public static void refresh(Context ctx, Song song, boolean playing) {
        SharedPreferences.Editor e = prefs(ctx).edit();
        if (song != null) {
            e.putString(KEY_TITLE, song.getDisplayTitle())
                    .putString(KEY_ARTIST, song.getArtist())
                    .putString(KEY_COVER, song.getCustomCoverPath());
        } else {
            e.remove(KEY_TITLE).remove(KEY_ARTIST).remove(KEY_COVER);
        }
        e.putBoolean(KEY_PLAYING, playing && song != null).apply();
        updateAll(ctx);
    }

    public static void updateAll(Context ctx) {
        try {
            Context app = ctx.getApplicationContext();
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            int[] ids = manager.getAppWidgetIds(new ComponentName(app, PlayerWidgetProvider.class));
            if (ids == null || ids.length == 0) return;
            manager.updateAppWidget(ids, buildViews(app));
        } catch (Exception ignored) {
            // un widget nunca debe tirar la app
        }
    }

    private static RemoteViews buildViews(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String title = p.getString(KEY_TITLE, null);
        String artist = p.getString(KEY_ARTIST, null);
        String cover = p.getString(KEY_COVER, null);
        boolean playing = p.getBoolean(KEY_PLAYING, false);

        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_player);
        v.setTextViewText(R.id.widget_title, title != null ? title : ctx.getString(R.string.app_name));
        v.setTextViewText(R.id.widget_artist, title != null && artist != null
                ? artist : ctx.getString(R.string.widget_tap));
        v.setImageViewResource(R.id.widget_play,
                playing ? R.drawable.widget_ic_pause : R.drawable.widget_ic_play);

        Bitmap bmp = loadCover(cover);
        if (bmp != null) v.setImageViewBitmap(R.id.widget_cover, bmp);
        else v.setImageViewResource(R.id.widget_cover, R.drawable.logo_amp39);

        v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(ctx, 0,
                new Intent(ctx, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setOnClickPendingIntent(R.id.widget_prev, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        v.setOnClickPendingIntent(R.id.widget_play, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        v.setOnClickPendingIntent(R.id.widget_next, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT));
        return v;
    }

    /** Tecla multimedia dirigida al servicio de música (lo mismo que hace la notificación). */
    private static PendingIntent mediaKey(Context ctx, int keyCode) {
        Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
        i.setClass(ctx, MusicService.class);
        i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        return PendingIntent.getService(ctx, keyCode, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Carátula reducida (un RemoteViews no admite bitmaps grandes). */
    private static Bitmap loadCover(String path) {
        if (path == null || !path.startsWith("/")) return null;
        try {
            File f = new File(path);
            if (!f.isFile()) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > MAX_COVER_PX * 2) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
