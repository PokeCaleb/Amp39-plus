package com.amp39.player.data.repository;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Recuerda si la carpeta de música ya tuvo su primer escaneo. Después de ese, la lista solo
 * cambia cuando el usuario la actualiza.
 */
public final class LibraryScanState {

    private final File marker;

    /** @param marker archivo propio de esta instalación (no debe ir en copias de seguridad). */
    public LibraryScanState(File marker) { this.marker = marker; }

    /** @param folderUri carpeta elegida, o null si se leen las canciones del teléfono. */
    public static String key(String folderUri) {
        return folderUri != null ? folderUri : "phone";
    }

    public synchronized boolean isScanned(String folderUri) {
        if (!marker.isFile()) return false;
        byte[] data = new byte[(int) marker.length()];
        try (InputStream in = new FileInputStream(marker)) {
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n < 0) break;
                read += n;
            }
        } catch (IOException e) {
            return false;
        }
        return key(folderUri).equals(new String(data, StandardCharsets.UTF_8));
    }

    public synchronized void markScanned(String folderUri) {
        try (OutputStream out = new FileOutputStream(marker)) {
            out.write(key(folderUri).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Sin la marca, simplemente se volverá a escanear la próxima vez.
        }
    }

    /** El siguiente arranque o visita volverá a hacer el primer escaneo. */
    public synchronized void reset() {
        if (marker.exists()) marker.delete();
    }
}
