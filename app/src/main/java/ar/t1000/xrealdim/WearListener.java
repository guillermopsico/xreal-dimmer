package ar.t1000.xrealdim;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

/**
 * Órdenes del reloj (app Dimmer XREAL de Wear OS), camino /xreal/cmd:
 *   leer · dim=N (nivel del dimmer) · bri=N (brillo 0 a 8) · pan=0 / pan=1 (apagar / prender la imagen)
 *   vol=N (volumen multimedia del teléfono, que es el de los lentes cuando el sonido sale por ellos)
 * Contesta al reloj por /xreal/estado con "total;nivel;brillo;error;apagada;volumen;volumenMax"
 * (total 0 si no hay lentes; apagada 1 o 0).
 *
 * Batería del teléfono (para la complicación propia del reloj):
 *   el reloj pide por /xreal/batt/req y el teléfono contesta por /xreal/batt con "porcentaje;cargando"
 *   (porcentaje 0 a 100, -1 si no se pudo leer; cargando 1 o 0).
 */
public class WearListener extends WearableListenerService {
    static final String CMD = "/xreal/cmd", STATE = "/xreal/estado";
    static final String BATT_REQ = "/xreal/batt/req", BATT = "/xreal/batt";
    /** Throttle de respuestas de batería: evita contestar un flood de /xreal/batt/req
     *  (defensa aunque el reloj corra una versión vieja que entra en lazo). */
    private static long lastBattMs = 0L;
    private static final long MIN_BATT_MS = 15_000L;

    @Override public void onMessageReceived(MessageEvent e) {
        String path = e.getPath();
        String node = e.getSourceNodeId();
        if (BATT_REQ.equals(path)) { replyBattery(node); return; }
        if (!CMD.equals(path)) return;
        String cmd = new String(e.getData(), StandardCharsets.UTF_8).trim();
        Dimmer.Done reply = s -> {
            String err = s.error == null ? "" : s.error.replace(';', ',');
            android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
            String msg = Math.max(s.total, 0) + ";" + s.level + ";" + s.bright + ";" + err + ";" + (Black.showing() ? 1 : 0)
                    + ";" + am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                    + ";" + am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            Wearable.getMessageClient(getApplicationContext()).sendMessage(node, STATE, msg.getBytes(StandardCharsets.UTF_8));
        };
        int v = -1;
        try { if (cmd.length() > 4) v = Integer.parseInt(cmd.substring(4)); } catch (NumberFormatException ignored) {}
        if (cmd.startsWith("dim=") && v >= 0) Dimmer.run(this, v, reply);
        else if (cmd.startsWith("bri=") && v >= 0) Dimmer.bright(this, v, reply);
        else if (cmd.startsWith("vol=") && v >= 0) {
            android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
            int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.min(v, max), 0);
            Dimmer.run(this, Dimmer.READ, reply);
        }
        else if (cmd.startsWith("pan=") && v >= 0) {
            // La capa negra se pone en el hilo principal; la respuesta lleva el error si no se pudo
            String err = null;
            if (v == 0) err = Black.show(this); else Black.hide();
            String e2 = err;
            Dimmer.run(this, Dimmer.READ, s -> { if (e2 != null) s.error = e2; reply.done(s); });
        }
        else Dimmer.run(this, Dimmer.READ, reply);
    }

    /** Lee la batería del teléfono y la manda al reloj por /xreal/batt. */
    private void replyBattery(String node) {
        long now = System.currentTimeMillis();
        if (now - lastBattMs < MIN_BATT_MS) return; // throttle: corta el flood de pedidos
        lastBattMs = now;
        android.content.Intent bi = registerReceiver(null,
                new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        int pct = -1; boolean charging = false;
        if (bi != null) {
            int lvl = bi.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scl = bi.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            if (lvl >= 0 && scl > 0) pct = Math.round(lvl * 100f / scl);
            int st = bi.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                    || st == android.os.BatteryManager.BATTERY_STATUS_FULL;
        }
        String msg = pct + ";" + (charging ? 1 : 0);
        Wearable.getMessageClient(getApplicationContext()).sendMessage(node, BATT, msg.getBytes(StandardCharsets.UTF_8));
    }
}
