package ar.t1000.xrealdim.wear;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.wear.watchface.complications.data.ComplicationData;
import androidx.wear.watchface.complications.data.ComplicationText;
import androidx.wear.watchface.complications.data.ComplicationType;
import androidx.wear.watchface.complications.data.PlainComplicationText;
import androidx.wear.watchface.complications.data.RangedValueComplicationData;
import androidx.wear.watchface.complications.data.ShortTextComplicationData;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService;
import androidx.wear.watchface.complications.datasource.ComplicationRequest;

import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

/**
 * Complicación propia: batería del teléfono.
 * Muestra el último valor guardado (SharedPreferences) y de paso le pide al teléfono
 * uno fresco por el Data Layer (/xreal/batt/req). La respuesta la recibe {@link BattListener},
 * que la guarda y dispara un refresco de esta complicación.
 * No depende de SimpleWear.
 */
public class PhoneBattery extends ComplicationDataSourceService {
    static final String PREFS = "batt", KEY_PCT = "pct", KEY_TS = "ts";
    static final String REQ = "/xreal/batt/req";
    /** No pedir la batería al teléfono más de una vez por minuto (acota el tráfico Data Layer/BT). */
    static final long MIN_REQ_MS = 60_000L;

    @Override
    public ComplicationData getPreviewData(@NonNull ComplicationType type) {
        return build(type, 72);
    }

    @Override
    public void onComplicationRequest(@NonNull ComplicationRequest request,
                                      @NonNull ComplicationRequestListener listener) {
        android.content.SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int pct = sp.getInt(KEY_PCT, -1);
        long now = System.currentTimeMillis();
        if (now - sp.getLong(KEY_TS, 0L) > MIN_REQ_MS) { // throttle: evita el storm de pedidos al teléfono
            sp.edit().putLong(KEY_TS, now).apply();
            pedirAlTelefono();
        }
        try {
            listener.onComplicationData(build(request.getComplicationType(), pct));
        } catch (android.os.RemoteException ignored) { }
    }

    private ComplicationData build(ComplicationType type, int pct) {
        String txt = pct < 0 ? "--" : pct + "%";
        ComplicationText desc = new PlainComplicationText.Builder("Batería del teléfono").build();
        if (type == ComplicationType.RANGED_VALUE) {
            return new RangedValueComplicationData.Builder(
                    Math.max(pct, 0), 0f, 100f, desc)
                    .setText(new PlainComplicationText.Builder(txt).build())
                    .build();
        }
        return new ShortTextComplicationData.Builder(
                new PlainComplicationText.Builder(txt).build(), desc)
                .build();
    }

    private void pedirAlTelefono() {
        final Context ctx = getApplicationContext();
        Wearable.getNodeClient(ctx).getConnectedNodes().addOnSuccessListener(nodes -> {
            for (Node n : nodes)
                Wearable.getMessageClient(ctx).sendMessage(n.getId(), REQ, new byte[0]);
        });
    }
}
