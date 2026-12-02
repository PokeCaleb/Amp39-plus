package com.amp39.player.utils;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.MediaStore;
import com.amp39.player.data.model.Song;

/**
 * Ayudas para canciones del modo MediaStore (ruta absoluta + id de MediaStore).
 *
 * Desde Android 11 (API 30) una app NO puede editar ni borrar por ruta los archivos de
 * audio que creó otra app, aunque tenga permiso de lectura. El camino correcto es que el
 * sistema pida al usuario confirmación con MediaStore.createWriteRequest /
 * createDeleteRequest, y después leer/escribir por el URI de MediaStore (no por la ruta).
 *
 * Las canciones del modo carpeta (SAF, path "content://...") no pasan por aquí: su permiso
 * lo da el selector de carpetas.
 */
public final class MediaStoreAccess {

    private MediaStoreAccess() {}

    /** true si la canción viene del modo MediaStore (ruta de archivo, no content://). */
    public static boolean isMediaStoreSong(Song song) {
        String p = song.getPath();
        return p != null && !p.startsWith("content://");
    }

    /** true si en este dispositivo hace falta pedir permiso al sistema para modificarla. */
    public static boolean needsUserGrant(Song song) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isMediaStoreSong(song);
    }

    /** URI de MediaStore de la canción (su id es el _ID de MediaStore en este modo). */
    public static Uri mediaUri(Song song) {
        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        return ContentUris.withAppendedId(collection, song.getId());
    }

    /** true si la app ya tiene concedida la escritura sobre este archivo. */
    public static boolean hasWriteGrant(Context ctx, Song song) {
        if (!needsUserGrant(song)) return true;
        return ctx.checkUriPermission(mediaUri(song), Process.myPid(), Process.myUid(),
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Qué debe usar TagWriter para leer/escribir: el URI de MediaStore donde el sistema
     * lo exige, o la ruta/URI de siempre en los demás casos.
     */
    public static String ioTarget(Song song) {
        return needsUserGrant(song) ? mediaUri(song).toString() : song.getPath();
    }
}
