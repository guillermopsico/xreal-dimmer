package ar.t1000.xrealdim;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.Toast;

/**
 * Widget de escritorio (teléfono y DeX): dimmer − / +, brillo − / +, las tres combinaciones y apagar la imagen.
 * Cada toque llega acá como broadcast; el resultado de cualquier cambio (también desde la app o el reloj)
 * vuelve a dibujar el widget con show().
 */
public class Widget extends AppWidgetProvider {
    private static final String A = "ar.t1000.xrealdim.W_";
    /** Último estado conocido; si el proceso se cerró, el widget muestra «tocar para leer». */
    private static Dimmer.State last;

    @Override public void onUpdate(Context ctx, AppWidgetManager wm, int[] ids) {
        draw(ctx.getApplicationContext());
        PendingResult pr = goAsync();
        Dimmer.run(ctx, Dimmer.READ, s -> pr.finish());
    }

    @Override public void onReceive(Context ctx, Intent i) {
        super.onReceive(ctx, i);
        String a = i.getAction();
        if (a == null || !a.startsWith(A)) return;
        Context app = ctx.getApplicationContext();
        String op = a.substring(A.length());
        if (op.equals("PANTALLA")) {
            if (Black.showing()) Black.hide();
            else {
                String err = Black.show(app);
                if (err != null) Toast.makeText(app, "Dimmer XREAL: " + err, Toast.LENGTH_SHORT).show();
            }
            draw(app);
            return;
        }
        PendingResult pr = goAsync();
        Dimmer.Done done = s -> pr.finish();
        switch (op) {
            case "DIM_MAS": Dimmer.run(app, Dimmer.DARKER, done); break;
            case "DIM_MENOS": Dimmer.run(app, Dimmer.LIGHTER, done); break;
            case "BRI_MAS": Dimmer.bright(app, Dimmer.BRIGHTER, done); break;
            case "BRI_MENOS": Dimmer.bright(app, Dimmer.DIMMER, done); break;
            case "C0": Combos.apply(app, 0, done); break;
            case "C1": Combos.apply(app, 1, done); break;
            case "C2": Combos.apply(app, 2, done); break;
            default: Dimmer.run(app, Dimmer.READ, done);
        }
    }

    /** Lo llama Dimmer después de cada operación. */
    static void show(Context ctx, Dimmer.State s) {
        last = s;
        draw(ctx);
    }

    static void draw(Context ctx) {
        AppWidgetManager wm = AppWidgetManager.getInstance(ctx);
        ComponentName me = new ComponentName(ctx, Widget.class);
        if (wm.getAppWidgetIds(me).length == 0) return;
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        Dimmer.State s = last;
        boolean ok = s != null && s.total > 0;
        String status;
        if (s == null) status = "Dimmer XREAL · tocar para leer";
        else if (s.needsPermission) status = "Abrir la app para dar el permiso";
        else if (!ok) status = s.missing ? "Sin lentes" : "Error: " + s.error;
        else status = Black.showing() ? "Imagen apagada" : "Dimmer XREAL";
        v.setTextViewText(R.id.w_status, status);
        v.setTextViewText(R.id.w_dim, ok ? "Dimmer\n" + Dimmer.name(s.level, s.total) : "Dimmer");
        v.setTextViewText(R.id.w_bri, ok && s.bright >= 0 ? "Brillo\n" + s.bright + " de " + XrealMcu.BRIGHT_MAX : "Brillo");
        int[] combos = { R.id.w_c0, R.id.w_c1, R.id.w_c2 };
        for (int k = 0; k < combos.length; k++) {
            Combos.Combo c = Combos.get(ctx, k);
            // Marcada si el dimmer y el brillo actuales son los de esa combinación
            boolean on = ok && Math.min(c.level, s.total - 1) == s.level && c.bright == s.bright;
            v.setTextViewText(combos[k], c.name);
            v.setInt(combos[k], "setBackgroundResource", on ? R.drawable.widget_btn_on : R.drawable.widget_btn);
            v.setOnClickPendingIntent(combos[k], pi(ctx, "C" + k));
        }
        boolean off = Black.showing();
        v.setTextViewText(R.id.w_screen, off ? "Prender" : "Apagar");
        v.setInt(R.id.w_screen, "setBackgroundResource", off ? R.drawable.widget_btn_on : R.drawable.widget_btn);
        v.setOnClickPendingIntent(R.id.w_screen, pi(ctx, "PANTALLA"));
        v.setOnClickPendingIntent(R.id.w_dim_less, pi(ctx, "DIM_MENOS"));
        v.setOnClickPendingIntent(R.id.w_dim_more, pi(ctx, "DIM_MAS"));
        v.setOnClickPendingIntent(R.id.w_bri_less, pi(ctx, "BRI_MENOS"));
        v.setOnClickPendingIntent(R.id.w_bri_more, pi(ctx, "BRI_MAS"));
        if (s != null && s.needsPermission) {
            Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            v.setOnClickPendingIntent(R.id.w_status, PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE));
        } else {
            v.setOnClickPendingIntent(R.id.w_status, pi(ctx, "LEER"));
        }
        wm.updateAppWidget(me, v);
    }

    private static PendingIntent pi(Context ctx, String op) {
        Intent i = new Intent(ctx, Widget.class).setAction(A + op);
        return PendingIntent.getBroadcast(ctx, op.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
