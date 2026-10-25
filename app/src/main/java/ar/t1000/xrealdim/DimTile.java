package ar.t1000.xrealdim;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Acceso del panel rápido: un toque pasa al nivel siguiente del dimmer. */
public class DimTile extends TileService {
    @Override public void onStartListening() { Dimmer.run(this, Dimmer.READ, this::show); }

    @Override public void onClick() {
        Dimmer.run(this, Dimmer.NEXT, s -> {
            if (s.needsPermission) openApp(); else show(s);
        });
    }

    private void show(Dimmer.State s) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setLabel("Dimmer XREAL");
        if (s.total > 0 && s.level >= 0) {
            t.setState(s.level > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setSubtitle(Dimmer.name(s.level, s.total));
        } else if (s.needsPermission) {
            t.setState(Tile.STATE_INACTIVE);
            t.setSubtitle("Tocar para dar permiso");
        } else {
            t.setState(Tile.STATE_UNAVAILABLE);
            t.setSubtitle("Sin lentes");
        }
        t.updateTile();
    }

    @SuppressWarnings("deprecation")
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }
}
