package ar.t1000.xrealdim;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Operaciones del dimmer en un hilo aparte; el resultado vuelve en el hilo principal. */
final class Dimmer {
    static final String ACTION_PERMISSION = "ar.t1000.xrealdim.USB_PERMISSION";

    static final class State {
        int total = -1, level = -1;
        String error, tx = "", rx = "";
        boolean needsPermission, missing;
    }

    interface Done { void done(State s); }

    /** setTo < 0: READ solo lee, NEXT pasa al siguiente (da la vuelta), DARKER/LIGHTER suben o bajan uno
     *  (sin dar la vuelta); otro valor: fijar ese nivel. */
    static final int READ = -1, NEXT = -2, DARKER = -3, LIGHTER = -4;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Un solo hilo: los cambios se aplican en el orden en que se pidieron (importa al arrastrar la barra). */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /** Recibe todos los resultados (lo usa la pastilla flotante para mostrar el nivel al día). */
    static Done watcher;

    static void run(Context ctx, int setTo, Done done) {
        Context app = ctx.getApplicationContext();
        WORKER.execute(() -> {
            State s = work(app, setTo);
            MAIN.post(() -> {
                if (done != null) done.done(s);
                if (watcher != null && watcher != done) watcher.done(s);
            });
        });
    }

    private static synchronized State work(Context ctx, int setTo) {
        State s = new State();
        UsbManager um = ctx.getSystemService(UsbManager.class);
        UsbDevice dev = XrealMcu.find(um);
        if (dev == null) {
            s.missing = true;
            UsbDevice other = XrealMcu.findAnyXreal(um);
            s.error = other == null ? "No hay lentes XREAL conectados"
                    : String.format("Lentes XREAL conectados (producto 0x%04X), pero no son Air 2 Pro", other.getProductId());
            return s;
        }
        if (!um.hasPermission(dev)) { s.needsPermission = true; s.error = "Falta el permiso para usar los lentes"; return s; }
        try (XrealMcu mcu = new XrealMcu(um, dev)) {
            try {
                s.total = mcu.ecTotal();
                s.level = mcu.ecLevel();
                if (setTo == NEXT && s.total > 0) setTo = (s.level + 1) % s.total;
                else if (setTo == DARKER) setTo = Math.min(s.level + 1, s.total - 1);
                else if (setTo == LIGHTER) setTo = Math.max(s.level - 1, 0);
                if (setTo == s.level) setTo = READ; // ya está en el extremo
                if (setTo >= 0) {
                    if (s.total > 0 && setTo >= s.total) throw new Exception("Nivel fuera de rango");
                    mcu.setEcLevel(setTo);
                    s.level = mcu.ecLevel();
                }
            } finally {
                s.tx = mcu.lastTx; s.rx = mcu.lastRx;
            }
        } catch (Exception e) {
            s.error = e.getMessage();
        }
        return s;
    }

    static void requestPermission(Context ctx) {
        UsbManager um = ctx.getSystemService(UsbManager.class);
        UsbDevice dev = XrealMcu.find(um);
        if (dev == null) return;
        Intent i = new Intent(ACTION_PERMISSION).setPackage(ctx.getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        um.requestPermission(dev, pi);
    }

    static String name(int level, int total) {
        if (total <= 1) return "Nivel " + level;
        if (level == 0) return "Claro";
        if (level == total - 1) return "Oscuro";
        return "Medio " + level;
    }
}
