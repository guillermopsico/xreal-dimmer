package ar.t1000.xrealdim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * Al conectar los lentes pone sola la última combinación aplicada.
 * El MCU tarda un poco en arrancar: se intenta a los 2 s y se repite hasta 3 veces.
 */
public class Attach extends BroadcastReceiver {
    private static final int TRIES = 3, WAIT_MS = 2000;

    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context ctx, Intent i) {
        if (!UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(i.getAction())) return;
        UsbDevice d = i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        if (d == null || d.getVendorId() != XrealMcu.VENDOR) return;
        Context app = ctx.getApplicationContext();
        if (!Combos.auto(app) || Combos.last(app) < 0) return;
        PendingResult pr = goAsync();
        attempt(app, pr, 1);
    }

    private static void attempt(Context app, PendingResult pr, int n) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> Combos.applyLast(app, s -> {
            if (s.error != null && !s.needsPermission && n < TRIES) { attempt(app, pr, n + 1); return; }
            if (s.error == null)
                Toast.makeText(app, "Dimmer XREAL: " + Combos.get(app, Combos.last(app)).name, Toast.LENGTH_SHORT).show();
            pr.finish();
        }), WAIT_MS);
    }
}
