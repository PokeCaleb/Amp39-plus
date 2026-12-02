package com.amp39.player.downloads;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * yt-dlp descarga a una carpeta temporal de la app; después el archivo se copia a la carpeta que
 * el usuario eligió con el selector del sistema (SAF). Si ya existe uno con el mismo nombre, el
 * sistema le añade un número en vez de sobrescribirlo.
 */
final class SafSaver {

    private SafSaver() {}

    static Uri copyToTree(Context ctx, String treeUriString, File file,
                          BooleanSupplier cancelled) throws IOException {
        if (cancelled.getAsBoolean()) throw new IOException("Cancelada");
        Uri tree = Uri.parse(treeUriString);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri dest = DocumentsContract.createDocument(ctx.getContentResolver(), parent, mimeFor(file.getName()), file.getName());
        if (dest == null) throw new IOException("No se pudo crear el archivo en la carpeta elegida.");

        try (InputStream in = new FileInputStream(file);
             OutputStream out = ctx.getContentResolver().openOutputStream(dest)) {
            if (out == null) throw new IOException("No se pudo escribir en la carpeta elegida.");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (cancelled.getAsBoolean()) throw new IOException("Cancelada");
                out.write(buf, 0, n);
            }
            out.flush();
            if (cancelled.getAsBoolean()) throw new IOException("Cancelada");
        } catch (IOException | RuntimeException e) {
            // No dejar un archivo a medias en la carpeta del usuario.
            try {
                DocumentsContract.deleteDocument(ctx.getContentResolver(), dest);
            } catch (Exception ignored) {}
            throw e;
        }
        return dest;
    }

    private static String mimeFor(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String ext = dot >= 0 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime != null ? mime : "application/octet-stream";
    }
}
