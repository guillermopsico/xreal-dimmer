package ar.t1000.xrealdim;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Combinaciones guardadas de dimmer + brillo. Tres lugares con nombre; la última aplicada
 * se vuelve a poner sola al conectar los lentes (si está activado).
 */
final class Combos {
    static final int COUNT = 3;
    /** Nivel guardado como «el más oscuro que tengan los lentes» (Dimmer lo recorta al máximo). */
    static final int DARKEST = 99;

    private static final String PREFS = "combos";
    private static final String[] NAMES = { "Película", "Calle", "Noche" };
    private static final int[] LEVELS = { DARKEST, 0, DARKEST };
    private static final int[] BRIGHTS = { 5, 8, 2 };

    static final class Combo {
        String name;
        int level, bright;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static Combo get(Context c, int i) {
        SharedPreferences p = prefs(c);
        Combo k = new Combo();
        k.name = p.getString("nombre" + i, NAMES[i]);
        k.level = p.getInt("nivel" + i, LEVELS[i]);
        k.bright = p.getInt("brillo" + i, BRIGHTS[i]);
        return k;
    }

    static void save(Context c, int i, int level, int bright) {
        prefs(c).edit().putInt("nivel" + i, level).putInt("brillo" + i, bright).apply();
    }

    static void rename(Context c, int i, String name) { prefs(c).edit().putString("nombre" + i, name).apply(); }

    static int last(Context c) { return prefs(c).getInt("ultima", -1); }

    static boolean auto(Context c) { return prefs(c).getBoolean("alconectar", true); }

    static void setAuto(Context c, boolean on) { prefs(c).edit().putBoolean("alconectar", on).apply(); }

    static void apply(Context c, int i, Dimmer.Done done) {
        prefs(c).edit().putInt("ultima", i).apply();
        Combo k = get(c, i);
        Dimmer.apply(c, k.level, k.bright, done);
    }

    /** Pone la última combinación aplicada, si está activado aplicarla al conectar. Devuelve false si no hay nada que poner. */
    static boolean applyLast(Context c, Dimmer.Done done) {
        int i = last(c);
        if (!auto(c) || i < 0 || i >= COUNT) return false;
        Combo k = get(c, i);
        Dimmer.apply(c, k.level, k.bright, done);
        return true;
    }

    static String describe(Combo k, int total) {
        String lv = k.level >= DARKEST || (total > 0 && k.level >= total - 1) ? "Oscuro" : total > 0 ? Dimmer.name(k.level, total) : "Nivel " + k.level;
        return lv + " · brillo " + k.bright;
    }
}
