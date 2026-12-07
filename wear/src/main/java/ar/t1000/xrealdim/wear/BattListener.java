package ar.t1000.xrealdim.wear;

import android.content.ComponentName;

import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;

import java.nio.charset.StandardCharsets;

/**
 * Recibe la batería del teléfono por /xreal/batt ("porcentaje;cargando"), la guarda
 * y dispara un refresco de la complicación {@link PhoneBattery}.
 */
public class BattListener extends WearableListenerService {
    static final String BATT = "/xreal/batt";

    @Override public void onMessageReceived(MessageEvent e) {
        if (!BATT.equals(e.getPath())) return;
        String s = new String(e.getData(), StandardCharsets.UTF_8).trim();
        int pct = -1;
        try { pct = Integer.parseInt(s.split(";")[0].trim()); } catch (Exception ignored) {}
        getSharedPreferences(PhoneBattery.PREFS, MODE_PRIVATE)
                .edit().putInt(PhoneBattery.KEY_PCT, pct).apply();
        ComplicationDataSourceUpdateRequester
                .create(this, new ComponentName(this, PhoneBattery.class))
                .requestUpdateAll();
    }
}
