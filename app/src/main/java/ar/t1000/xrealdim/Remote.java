package ar.t1000.xrealdim;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * Control desde otras apps (Key Mapper, Tasker, adb) con un broadcast:
 *   ar.t1000.xrealdim.OSCURECER   un nivel más oscuro
 *   ar.t1000.xrealdim.ACLARAR     un nivel más claro
 *   ar.t1000.xrealdim.SIGUIENTE   nivel siguiente, dando la vuelta (como el botón de los lentes)
 *   ar.t1000.xrealdim.NIVEL       con el extra entero "nivel"
 */
public class Remote extends BroadcastReceiver {
    static final String PKG = "ar.t1000.xrealdim.";

    @Override public void onReceive(Context ctx, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        int op;
        if (a.equals(PKG + "OSCURECER")) op = Dimmer.DARKER;
        else if (a.equals(PKG + "ACLARAR")) op = Dimmer.LIGHTER;
        else if (a.equals(PKG + "SIGUIENTE")) op = Dimmer.NEXT;
        else if (a.equals(PKG + "NIVEL")) op = i.getIntExtra("nivel", Dimmer.READ);
        else return;
        Context app = ctx.getApplicationContext();
        PendingResult pr = goAsync();
        Dimmer.run(app, op, s -> {
            String msg = s.error != null && s.total < 0 ? "Dimmer XREAL: " + s.error
                    : "Dimmer: " + Dimmer.name(s.level, s.total);
            Toast.makeText(app, msg, Toast.LENGTH_SHORT).show();
            TileService.requestListeningState(app, new ComponentName(app, DimTile.class));
            pr.finish();
        });
    }
}
