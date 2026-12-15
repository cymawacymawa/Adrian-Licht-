package de.adrian.licht;

import android.content.Context;

/** Schüttel-Zähler mit Erfolgen. */
final class Stats {
    static final int[] MILESTONES = {1, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000};
    static final String[] BADGES = {"🐣", "✨", "🔦", "⚡", "💪", "🔥", "🚀", "👑", "🦸", "🌟"};
    static final String[] TITLES = {
            "Erstes Mal geschüttelt", "Warm geschüttelt", "Lichtbringer", "Blitz-Hand",
            "Schüttel-Profi", "Feuer-Arm", "Raketen-Schüttler", "Schüttel-König",
            "Superheld", "Legende"};

    private Stats() {}

    /** Zählt ein Schütteln. @return Index des gerade erreichten Erfolgs oder -1. */
    static int countShake(Context ctx) {
        int n = Prefs.shakeCount(ctx) + 1;
        Prefs.get(ctx).edit().putInt(Prefs.KEY_COUNT, n).apply();
        for (int i = 0; i < MILESTONES.length; i++) if (MILESTONES[i] == n) return i;
        return -1;
    }

    /** Anzahl erreichter Erfolge. */
    static int reached(int count) {
        int r = 0;
        for (int m : MILESTONES) if (count >= m) r++;
        return r;
    }

    /** Nächstes Ziel oder -1, wenn alle geschafft. */
    static int next(int count) {
        for (int m : MILESTONES) if (count < m) return m;
        return -1;
    }
}
