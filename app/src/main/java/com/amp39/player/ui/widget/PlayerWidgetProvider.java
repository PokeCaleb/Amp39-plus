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
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.RemoteViews;
import com.amp39.player.R;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.service.FavoriteSync;
import com.amp39.player.data.service.MusicService;
import java.io.File;

/**
 * Widget de pantalla de inicio. Hay tres formas (tarjeta, barra y cuadrado) y las tres comparten
 * este código: carátula con esquinas redondeadas, título, artista, anterior / reproducir /
 * siguiente y el corazón de favoritos.
 *
 * Los botones envían teclas multimedia al servicio de música (las mismas que usan los audífonos
 * o la notificación). El corazón avisa a este mismo receptor, que cambia el favorito en la base
 * de datos aunque la app esté cerrada.
 *
 * El estado se guarda en preferencias para que el widget siga mostrando la última canción.
 */
public class PlayerWidgetProvider extends AppWidgetProvider {

    static final int KIND_CARD = 0, KIND_BAR = 1, KIND_SQUARE = 2;
    private static final String ACTION_FAVORITE = "com.amp39.player.widget.FAVORITE";

    private static final String PREFS = "widget_state";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_COVER = "cover";
    private static final String KEY_PLAYING = "playing";
    private static final String KEY_SONG_ID = "song_id";
    private static final String KEY_FAV = "favorite";

    protected int layoutRes() { return R.layout.widget_player; }
    protected int kind() { return KIND_CARD; }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int appWidgetId, Bundle newOptions) {
        updateAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && ACTION_FAVORITE.equals(intent.getAction())) {
            FavoriteSync.toggleAsync(context, prefs(context).getLong(KEY_SONG_ID, 0L));
            return;
        }
        super.onReceive(context, intent);
    }

    /** La llama el reproductor cuando cambia la canción o el estado de reproducción. */
    public static void refresh(Context ctx, Song song, boolean playing) {
        SharedPreferences p = prefs(ctx);
        long oldId = p.getLong(KEY_SONG_ID, 0L);
        SharedPreferences.Editor e = p.edit();
        if (song != null) {
            e.putString(KEY_TITLE, song.getDisplayTitle())
                    .putString(KEY_ARTIST, song.getArtist())
                    .putString(KEY_COVER, song.getCustomCoverPath())
                    .putLong(KEY_SONG_ID, song.getId());
            if (song.getId() != oldId) e.putBoolean(KEY_FAV, song.isFavorite());
        } else {
            e.remove(KEY_TITLE).remove(KEY_ARTIST).remove(KEY_COVER)
                    .remove(KEY_SONG_ID).remove(KEY_FAV);
        }
        e.putBoolean(KEY_PLAYING, playing && song != null).apply();
        updateAll(ctx);
        if (song != null && song.getId() != oldId) {
            // El corazón se confirma con la base de datos, no con la copia que viaja en la cola.
            final long id = song.getId();
            final Context app = ctx.getApplicationContext();
            FavoriteSync.queryAsync(app, id, fav -> onFavoriteChanged(app, id, fav));
        }
    }

    /** Cambió el favorito de alguna canción: si es la que muestra el widget, se repinta. */
    public static void onFavoriteChanged(Context ctx, long songId, boolean favorite) {
        SharedPreferences p = prefs(ctx);
        if (p.getLong(KEY_SONG_ID, 0L) != songId) return;
        if (p.getBoolean(KEY_FAV, false) == favorite) return;
        p.edit().putBoolean(KEY_FAV, favorite).apply();
        updateAll(ctx);
    }

    public static void updateAll(Context ctx) {
        try {
            Context app = ctx.getApplicationContext();
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            updateKind(app, manager, PlayerWidgetProvider.class, KIND_CARD, R.layout.widget_player);
            updateKind(app, manager, PlayerWidgetBarProvider.class, KIND_BAR, R.layout.widget_player_bar);
            updateKind(app, manager, PlayerWidgetSquareProvider.class, KIND_SQUARE, R.layout.widget_player_square);
        } catch (Exception ignored) {
            // un widget nunca debe tirar la app
        }
    }

    private static void updateKind(Context app, AppWidgetManager manager,
                                   Class<?> cls, int kind, int layout) {
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, cls));
        if (ids == null) return;
        for (int id : ids) {
            try {
                manager.updateAppWidget(id,
                        buildViews(app, kind, layout, manager.getAppWidgetOptions(id)));
            } catch (Exception ignored) {}
        }
    }

    private static RemoteViews buildViews(Context ctx, int kind, int layout, Bundle options) {
        SharedPreferences p = prefs(ctx);
        String title = p.getString(KEY_TITLE, null);
        String artist = p.getString(KEY_ARTIST, null);
        String cover = p.getString(KEY_COVER, null);
        boolean playing = p.getBoolean(KEY_PLAYING, false);
        boolean fav = p.getBoolean(KEY_FAV, false) && title != null;
        float density = ctx.getResources().getDisplayMetrics().density;

        RemoteViews v = new RemoteViews(ctx.getPackageName(), layout);
        v.setTextViewText(R.id.widget_title, title != null ? title : ctx.getString(R.string.app_name));
        v.setTextViewText(R.id.widget_artist, title != null && artist != null
                ? artist : ctx.getString(R.string.widget_tap));
        v.setImageViewResource(R.id.widget_play,
                playing ? R.drawable.widget_ic_pause : R.drawable.widget_ic_play);
        v.setImageViewResource(R.id.widget_fav,
                fav ? R.drawable.widget_ic_heart_on : R.drawable.widget_ic_heart);
        v.setContentDescription(R.id.widget_fav, ctx.getString(
                fav ? R.string.remove_from_favorites : R.string.add_to_favorites));

        // Tamaño de la carátula según la forma; en el cuadrado llena todo el widget.
        int wPx, hPx;
        float radiusPx;
        if (kind == KIND_SQUARE) {
            int wDp = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110) : 110;
            int hDp = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110) : 110;
            wPx = Math.max(1, Math.round(Math.max(wDp, 110) * density));
            hPx = Math.max(1, Math.round(Math.max(hDp, 110) * density));
            float scale = Math.min(1f, 480f / Math.max(wPx, hPx));
            radiusPx = 24f * density * scale;
            wPx = Math.round(wPx * scale);
            hPx = Math.round(hPx * scale);
        } else {
            int dp = kind == KIND_BAR ? 52 : 96;
            wPx = hPx = Math.round(Math.min(dp * density, 320f));
            radiusPx = wPx * 0.18f;
        }
        Bitmap src = loadCover(cover);
        if (src == null && title != null) src = loadAlbumArt(ctx, p.getLong(KEY_SONG_ID, 0L));
        if (src == null) src = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.logo_amp39);
        Bitmap shaped = src != null ? rounded(src, wPx, hPx, radiusPx) : null;
        if (shaped != null) v.setImageViewBitmap(R.id.widget_cover, shaped);
        else v.setImageViewResource(R.id.widget_cover, R.drawable.logo_amp39);

        v.setOnClickPendingIntent(R.id.widget_root, openApp(ctx));
        v.setOnClickPendingIntent(R.id.widget_prev, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        v.setOnClickPendingIntent(R.id.widget_play, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        v.setOnClickPendingIntent(R.id.widget_next, mediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT));
        Intent favIntent = new Intent(ctx, PlayerWidgetProvider.class).setAction(ACTION_FAVORITE);
        v.setOnClickPendingIntent(R.id.widget_fav, PendingIntent.getBroadcast(ctx, 7, favIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }

    /** Abre la app: si ya estaba abierta, la trae al frente en vez de crear otra. */
    static PendingIntent openApp(Context ctx) {
        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        if (launch == null) launch = new Intent(ctx, com.amp39.player.ui.main.MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(ctx, 0, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Tecla multimedia dirigida al servicio de música (lo mismo que hace la notificación). */
    private static PendingIntent mediaKey(Context ctx, int keyCode) {
        Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
        i.setClass(ctx, MusicService.class);
        i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        return PendingIntent.getService(ctx, keyCode, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Recorta la imagen al tamaño pedido (centrada) y redondea las esquinas. */
    private static Bitmap rounded(Bitmap src, int w, int h, float radius) {
        try {
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            float scale = Math.max((float) w / src.getWidth(), (float) h / src.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate((w - src.getWidth() * scale) / 2f, (h - src.getHeight() * scale) / 2f);
            BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(m);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            paint.setShader(shader);
            new Canvas(out).drawRoundRect(new RectF(0, 0, w, h), radius, radius, paint);
            return out;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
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
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Carátula del sistema (la incrustada en el archivo) cuando la canción no tiene una propia. */
    private static Bitmap loadAlbumArt(Context ctx, long songId) {
        if (songId <= 0) return null;
        try (java.io.InputStream in = ctx.getContentResolver().openInputStream(
                android.net.Uri.parse("content://media/external/audio/albumart/" + songId))) {
            if (in == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
