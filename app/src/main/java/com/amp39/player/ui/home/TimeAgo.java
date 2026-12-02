package com.amp39.player.ui.home;

/** Tiempo transcurrido en pocas letras: "5 min", "9 horas", "4 días". */
final class TimeAgo {

    private TimeAgo() {}

    static String format(long now, long then) {
        long minutes = Math.max(0, now - then) / 60_000;
        if (minutes < 1) return "ahora";
        if (minutes < 60) return minutes + " min";
        long hours = minutes / 60;
        if (hours < 24) return hours == 1 ? "1 hora" : hours + " horas";
        long days = hours / 24;
        if (days < 30) return days == 1 ? "1 día" : days + " días";
        long months = days / 30;
        if (months < 12) return months == 1 ? "1 mes" : months + " meses";
        long years = Math.max(1, days / 365);
        return years == 1 ? "1 año" : years + " años";
    }
}
