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

/** Operaciones del dimmer y del brillo en un hilo aparte; el resultado vuelve en el hilo principal. */
final class Dimmer {
    static final String ACTION_PERMISSION = "ar.t1000.xrealdim.USB_PERMISSION";

    static final class State {
        int total = -1, level = -1;
        /** Nivel del dimmer antes de este cambio (para volver a él). */
        int prevLevel = -1;
        /** Brillo de la imagen, 0..XrealMcu.BRIGHT_MAX; -1 si no se pudo leer. */
        int bright = -1;
        /** Solo los llena info(): número de serie, versión y temperaturas (XrealMcu.NO_TEMP si no llegaron). */
        String serial, version, tempRaw = "";
        int temp1 = XrealMcu.NO_TEMP, temp2 = XrealMcu.NO_TEMP;
        String error, tx = "", rx = "";
        boolean needsPermission, missing;
    }

    interface Done { void done(State s); }

    /** setTo < 0: READ solo lee, NEXT pasa al siguiente (da la vuelta), DARKER/LIGHTER suben o bajan uno
     *  (sin dar la vuelta); otro valor: fijar ese nivel. */
    static final int READ = -1, NEXT = -2, DARKER = -3, LIGHTER = -4;
    /** Para el brillo: READ, BRIGHTER/DIMMER (uno más o uno menos, sin dar la vuelta) u otro valor (fijar ese brillo). */
    static final int BRIGHTER = -5, DIMMER = -6;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Un solo hilo: los cambios se aplican en el orden en que se pidieron (importa al arrastrar la barra). */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /** Recibe todos los resultados (lo usa la pastilla flotante para mostrar el nivel al día). */
    static Done watcher;

    static void run(Context ctx, int setTo, Done done) { run(ctx, setTo, READ, done); }

    static void bright(Context ctx, int setBright, Done done) { run(ctx, READ, setBright, done); }

    /** Fija dimmer y brillo juntos (una combinación guardada). Un nivel mayor que el máximo queda en el más oscuro. */
    static void apply(Context ctx, int level, int bright, Done done) { run(ctx, level, bright, done); }

    /** Además de leer el estado: número de serie y versión del firmware. */
    static void info(Context ctx, Done done) { run(ctx, READ, READ, true, done); }

    /** Solo escucha 1 s los avisos de temperatura (llegan cada 20 s). En tramos cortos para no demorar los toques. */
    static void listen(Context ctx, Done done) {
        Context app = ctx.getApplicationContext();
        WORKER.execute(() -> {
            State s = new State();
            UsbManager um = app.getSystemService(UsbManager.class);
            UsbDevice dev = XrealMcu.find(um);
            if (dev == null) s.missing = true;
            else if (um.hasPermission(dev)) {
                try (XrealMcu mcu = new XrealMcu(um, dev)) {
                    mcu.listenTemps(1000);
                    s.temp1 = mcu.temp1; s.temp2 = mcu.temp2; s.tempRaw = mcu.lastTemp;
                } catch (Exception e) {
                    s.error = e.getMessage();
                }
            }
            MAIN.post(() -> done.done(s));
        });
    }

    private static void run(Context ctx, int setTo, int setBright, Done done) { run(ctx, setTo, setBright, false, done); }

    private static void run(Context ctx, int setTo, int setBright, boolean info, Done done) {
        Context app = ctx.getApplicationContext();
        WORKER.execute(() -> {
            State s = work(app, setTo, setBright, info);
            MAIN.post(() -> {
                if (done != null) done.done(s);
                if (watcher != null && watcher != done) watcher.done(s);
                Widget.show(app, s);
            });
        });
    }

    /** Último brillo fijado desde la app mientras los lentes siguen conectados (-1: ninguno).
     *  Hace falta porque 0x03 devuelve el brillo guardado en la memoria de los lentes, no el que se acaba de poner. */
    private static int knownBright = -1;

    private static synchronized State work(Context ctx, int setTo, int setBright, boolean info) {
        State s = new State();
        UsbManager um = ctx.getSystemService(UsbManager.class);
        UsbDevice dev = XrealMcu.find(um);
        if (dev == null) {
            s.missing = true;
            knownBright = -1;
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
                s.prevLevel = s.level;
                if (setTo == NEXT && s.total > 0) setTo = (s.level + 1) % s.total;
                else if (setTo == DARKER) setTo = Math.min(s.level + 1, s.total - 1);
                else if (setTo == LIGHTER) setTo = Math.max(s.level - 1, 0);
                if (setTo == s.level) setTo = READ; // ya está en el extremo
                if (setTo >= 0) {
                    if (s.total > 0 && setTo >= s.total) setTo = s.total - 1;
                    mcu.setEcLevel(setTo);
                    s.level = mcu.ecLevel();
                }
                s.bright = knownBright >= 0 ? knownBright : mcu.brightness();
                if (setBright == BRIGHTER) setBright = Math.min(s.bright + 1, XrealMcu.BRIGHT_MAX);
                else if (setBright == DIMMER) setBright = Math.max(s.bright - 1, 0);
                if (setBright >= 0) {
                    if (setBright > XrealMcu.BRIGHT_MAX) throw new Exception("Brillo fuera de rango");
                    mcu.setBrightness(setBright);
                    s.bright = knownBright = setBright;
                }
                if (info) {
                    s.serial = mcu.glassId();
                    s.version = mcu.mcuVersion();
                }
            } finally {
                s.temp1 = mcu.temp1; s.temp2 = mcu.temp2; s.tempRaw = mcu.lastTemp;
                s.tx = mcu.lastTx; s.rx = mcu.lastRx;
            }
        } catch (Exception e) {
            s.error = e.getMessage();
        }
        return s;
    }

    interface Text { void done(String s); }

    /** Manda un comando cualquiera (pruebas desde adb) y devuelve envío, respuesta y avisos en texto. */
    static void raw(Context ctx, String id, String hexData, Text done) {
        Context app = ctx.getApplicationContext();
        WORKER.execute(() -> {
            String r;
            UsbManager um = app.getSystemService(UsbManager.class);
            UsbDevice dev = XrealMcu.find(um);
            if (dev == null || !um.hasPermission(dev)) r = "Sin lentes o sin permiso";
            else try (XrealMcu mcu = new XrealMcu(um, dev)) {
                String h = hexData == null ? "" : hexData.replace(" ", "");
                byte[] d = new byte[h.length() / 2];
                for (int k = 0; k < d.length; k++) d[k] = (byte) Integer.parseInt(h.substring(2 * k, 2 * k + 2), 16);
                String err = "";
                try { mcu.request(Integer.parseInt(id, 16), d); } catch (Exception e) { err = " · " + e.getMessage(); }
                r = "envío " + mcu.lastTx + " · respuesta " + mcu.lastRx + err;
            } catch (Exception e) {
                r = "Error: " + e.getMessage();
            }
            String out = r;
            MAIN.post(() -> done.done(out));
        });
    }

    static void requestPermission(Context ctx) {
        UsbManager um = ctx.getSystemService(UsbManager.class);
        UsbDevice dev = XrealMcu.find(um);
        if (dev == null) return;
        Intent i = new Intent(ACTION_PERMISSION).setPackage(ctx.getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        um.requestPermission(dev, pi);
    }

    static String brightName(int b) {
        if (b < 0) return "—";
        return "Brillo " + b + " de " + XrealMcu.BRIGHT_MAX;
    }

    static String name(int level, int total) {
        if (total <= 1) return "Nivel " + level;
        if (level == 0) return "Claro";
        if (level == total - 1) return "Oscuro";
        return "Medio " + level;
    }
}
