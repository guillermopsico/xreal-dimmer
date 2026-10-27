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
 *   ar.t1000.xrealdim.BRILLO_MAS  brillo de la imagen un paso más alto
 *   ar.t1000.xrealdim.BRILLO_MENOS brillo un paso más bajo
 *   ar.t1000.xrealdim.BRILLO      con el extra entero "brillo" (0 a 8)
 * Para probar comandos del firmware (solo por adb; la respuesta va al logcat con la etiqueta XrealCrudo):
 *   ar.t1000.xrealdim.CRUDO       extras "id" (msgid en hex) y "datos" (bytes en hex, opcional), ej. id 72 datos 00000000
 */
public class Remote extends BroadcastReceiver {
    static final String PKG = "ar.t1000.xrealdim.";

    @Override public void onReceive(Context ctx, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        Context app = ctx.getApplicationContext();
        if (a.equals(PKG + "CRUDO")) {
            PendingResult pr = goAsync();
            Dimmer.raw(app, i.getStringExtra("id"), i.getStringExtra("datos"), r -> {
                android.util.Log.i("XrealCrudo", r);
                pr.finish();
            });
            return;
        }
        int b = Dimmer.READ;
        if (a.equals(PKG + "BRILLO_MAS")) b = Dimmer.BRIGHTER;
        else if (a.equals(PKG + "BRILLO_MENOS")) b = Dimmer.DIMMER;
        else if (a.equals(PKG + "BRILLO")) b = i.getIntExtra("brillo", Dimmer.READ);
        if (b != Dimmer.READ || a.equals(PKG + "BRILLO")) {
            PendingResult pr = goAsync();
            Dimmer.bright(app, b, s -> {
                Toast.makeText(app, s.bright < 0 ? "Dimmer XREAL: " + s.error : Dimmer.brightName(s.bright), Toast.LENGTH_SHORT).show();
                pr.finish();
            });
            return;
        }
        int op;
        if (a.equals(PKG + "OSCURECER")) op = Dimmer.DARKER;
        else if (a.equals(PKG + "ACLARAR")) op = Dimmer.LIGHTER;
        else if (a.equals(PKG + "SIGUIENTE")) op = Dimmer.NEXT;
        else if (a.equals(PKG + "NIVEL")) op = i.getIntExtra("nivel", Dimmer.READ);
        else return;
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
