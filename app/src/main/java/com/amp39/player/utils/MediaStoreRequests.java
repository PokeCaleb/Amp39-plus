package com.amp39.player.utils;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import com.amp39.player.data.model.Song;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Lanza los diálogos del sistema (Android 11+) que dan permiso para modificar o borrar un
 * archivo de audio de MediaStore. Se crea UNA vez por Activity, como campo, porque registra
 * un ActivityResultLauncher (debe hacerse antes de que la Activity pase a STARTED):
 *
 *     private final MediaStoreRequests mediaRequests = new MediaStoreRequests(this);
 *
 * El callback SIEMPRE se invoca (true = concedido / borrado, false = rechazado o error).
 * Si el sistema no necesita pedir nada (Android < 11, o canción de carpeta SAF), el callback
 * recibe true de inmediato.
 */
public class MediaStoreRequests {

    public interface Result { void onResult(boolean ok); }

    private final Supplier<Context> context;
    private final ActivityResultLauncher<IntentSenderRequest> launcher;
    private Result pending;

    public MediaStoreRequests(ComponentActivity activity) {
        this(activity, () -> activity);
    }

    /** Sirve tanto para una Activity como para un Fragment. */
    public MediaStoreRequests(ActivityResultCaller caller, Supplier<Context> context) {
        // OJO: este constructor corre como inicializador de campo, cuando todavía no hay
        // contexto: aquí NO se puede llamar a context.get().
        this.context = context;
        this.launcher = caller.registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(), r -> {
                    Result cb = pending;
                    pending = null;
                    if (cb != null) cb.onResult(r.getResultCode() == Activity.RESULT_OK);
                });
    }

    /** Pide permiso de escritura sobre el archivo si todavía no lo hay. */
    public void requestWrite(Song song, Result cb) {
        if (!MediaStoreAccess.needsUserGrant(song) || MediaStoreAccess.hasWriteGrant(context.get().getApplicationContext(), song)) {
            cb.onResult(true);
            return;
        }
        launch(song, false, cb);
    }

    /** Pide al sistema borrar el archivo (muestra su propia confirmación). */
    public void requestDelete(Song song, Result cb) {
        if (!MediaStoreAccess.needsUserGrant(song)) {
            cb.onResult(false);
            return;
        }
        launch(song, true, cb);
    }

    private void launch(Song song, boolean delete, Result cb) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            cb.onResult(false);
            return;
        }
        try {
            ContentResolver resolver = context.get().getContentResolver();
            List<Uri> uris = Collections.singletonList(MediaStoreAccess.mediaUri(song));
            PendingIntent pi = delete
                    ? MediaStore.createDeleteRequest(resolver, uris)
                    : MediaStore.createWriteRequest(resolver, uris);
            pending = cb;
            launcher.launch(new IntentSenderRequest.Builder(pi.getIntentSender()).build());
        } catch (Exception e) {
            pending = null;
            cb.onResult(false);
        }
    }
}
