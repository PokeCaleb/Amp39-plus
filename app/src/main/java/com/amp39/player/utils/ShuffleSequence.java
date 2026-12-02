package com.amp39.player.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Orden en que suenan las canciones con Aleatorio activado. Cada número es la posición de una
 * canción en la cola.
 */
public final class ShuffleSequence {

    private ShuffleSequence() {}

    /** Orden nuevo que empieza por la canción actual, para que después suenen TODAS las demás. */
    public static int[] startingAt(int count, int current, Random random) {
        List<Integer> others = new ArrayList<>(count);
        for (int i = 0; i < count; i++) if (i != current) others.add(i);
        java.util.Collections.shuffle(others, random);
        if (current >= 0 && current < count) others.add(0, current);
        return toArray(others);
    }

    /**
     * Mantiene el orden después de editar la cola (quitar, mover, agregar o cambiar carátula).
     *
     * @param previous ids de las canciones en el orden aleatorio anterior
     * @param queue    ids de la cola actual, en su orden normal
     * @param current  posición en la cola de la canción actual
     */
    public static int[] afterEdit(List<String> previous, List<String> queue, int current,
                                  Random random) {
        boolean[] used = new boolean[queue.size()];
        List<Integer> order = new ArrayList<>(queue.size());
        int lastKept = -1;
        for (String id : previous) {
            for (int i = 0; i < queue.size(); i++) {
                if (!used[i] && queue.get(i).equals(id)) {
                    used[i] = true;
                    order.add(i);
                    lastKept = Math.max(lastKept, i);
                    break;
                }
            }
        }
        for (int i = 0; i < queue.size(); i++) {
            if (used[i]) continue;
            int now = order.indexOf(current);
            if (i == current + 1 && now >= 0) {
                order.add(now + 1, i);                       // "Reproducir a continuación"
            } else if (i > lastKept) {
                order.add(i);                                // "Agregar a la cola": al final
            } else {
                int from = now + 1;
                order.add(from + random.nextInt(order.size() - from + 1), i);
            }
        }
        return toArray(order);
    }

    private static int[] toArray(List<Integer> list) {
        int[] result = new int[list.size()];
        for (int i = 0; i < result.length; i++) result[i] = list.get(i);
        return result;
    }
}
