package ar.t1000.xrealdim.wear;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Control del dimmer, del brillo y del volumen de los XREAL desde el reloj.
 * Los lentes están enchufados al teléfono: el reloj manda la orden a la app del teléfono
 * (camino /xreal/cmd) y ella contesta con el estado
 * (camino /xreal/estado: "total;nivel;brillo;error;apagada;volumen;volumenMax").
 *
 * Tres filas, Dimmer, Brillo y Volumen, con − y + grandes. La corona ajusta la fila marcada; tocar una fila la marca.
 * La pantalla cambia al instante y se corrige con la respuesta del teléfono.
 * Abajo, un botón apaga o prende la imagen de los lentes (el teléfono pone el dimmer en claro mientras está apagada).
 */
public class WatchActivity extends Activity implements MessageClient.OnMessageReceivedListener {
    static final String CMD = "/xreal/cmd", STATE = "/xreal/estado";
    private static final int BG = Color.BLACK, ROW = 0xFF161B21, BTN = 0xFF242B33, TEXT = 0xFFE8ECF0,
            DIM = 0xFF8A96A3, LABEL = 0xFFC3CDD6, ACCENT = 0xFF4FA3E0, ERR = 0xFFE07A5F, DOT_OFF = 0xFF3A434E;
    private static final int BRIGHT_MAX = 8;
    private static final int REPLY_TIMEOUT_MS = 4000, SEND_DELAY_MS = 150;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Filas: dimmer, brillo y volumen. */
    private static final int DIM_ROW = 0, BRIGHT_ROW = 1, VOL_ROW = 2;
    private static final String[] PREFIX = {"dim=", "bri=", "vol="};
    private TextView status, screenBtn;
    private final TextView[] values = new TextView[3];
    private final Dots[] dots = new Dots[3];
    private final LinearLayout[] rows = new LinearLayout[3];
    private FrameLayout frame;

    /** Estado mostrado. total < 0: todavía no se sabe. */
    private int total = -1, level = -1, bright = -1, vol = -1, volMax = -1;
    private boolean screenOff;
    /** Fila que mueve la corona. */
    private int crownRow = BRIGHT_ROW;
    private float crownAcc;
    private boolean waiting;

    private final Runnable noReply = () -> {
        waiting = false;
        showStatus("Sin respuesta", ERR);
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        // Pantalla redonda: todo centrado y con margen para que las esquinas de las filas no se corten
        int side = Math.round(getResources().getDisplayMetrics().widthPixels * 0.09f);
        col.setPadding(side, 0, side, 0);

        status = text("Buscando…", 12, DIM, false);
        status.setGravity(Gravity.CENTER);
        // Una sola línea corta: arriba la pantalla redonda es angosta y corta lo que sobra
        status.setMaxLines(1);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));

        String[] titles = {"Dimmer", "Brillo", "Volumen"};
        for (int i = 0; i < rows.length; i++) {
            rows[i] = row(titles[i], i);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(46));
            l.topMargin = dp(3);
            // Pantalla redonda: la primera y la última fila quedan donde el círculo es más angosto
            if (i != BRIGHT_ROW) l.leftMargin = l.rightMargin = dp(18);
            col.addView(rows[i], l);
        }

        screenBtn = text("", 12, TEXT, true);
        screenBtn.setGravity(Gravity.CENTER);
        screenBtn.setClickable(true);
        screenBtn.setOnClickListener(v -> {
            if (total < 0) { send("leer"); return; }
            screenOff = !screenOff;
            render();
            send(screenOff ? "pan=0" : "pan=1");
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        });
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(-2, dp(30));
        l3.topMargin = dp(5);
        l3.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(screenBtn, l3);

        frame.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        frame.setFocusable(true);
        frame.setFocusableInTouchMode(true);
        frame.setOnGenericMotionListener((v, e) -> crown(e));
        markRow();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        Wearable.getMessageClient(this).addListener(this);
        frame.requestFocus(); // la corona llega a la vista con foco
        send("leer");
    }

    @Override protected void onPause() {
        super.onPause();
        Wearable.getMessageClient(this).removeListener(this);
        main.removeCallbacksAndMessages(null);
    }

    // ---------- filas ----------

    private LinearLayout row(String title, int idx) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(2), dp(4), dp(2));

        TextView minus = roundButton("−");
        minus.setOnClickListener(v -> { select(idx); step(idx, -1); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); });
        r.addView(minus, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        // Títulos grandes y claros: en el reloj a 11 sp gris no se leían
        TextView t = text(title, 14, LABEL, true);
        t.setIncludeFontPadding(false);
        // Una línea: en las filas angostas «Volumen» se partía en dos; se achica lo justo
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        t.setGravity(Gravity.CENTER);
        mid.addView(t, new LinearLayout.LayoutParams(-1, dp(18)));
        TextView value = text("", 16, TEXT, true);
        value.setGravity(Gravity.CENTER);
        value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, TypedValue.COMPLEX_UNIT_SP);
        value.setIncludeFontPadding(false);
        mid.addView(value, new LinearLayout.LayoutParams(-1, dp(20)));
        Dots d = new Dots(this, ACCENT, DOT_OFF);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dp(5));
        dl.topMargin = dp(2);
        mid.addView(d, dl);
        mid.setOnClickListener(v -> select(idx));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -1, 1);
        ml.leftMargin = ml.rightMargin = dp(6);
        r.addView(mid, ml);

        TextView plus = roundButton("+");
        plus.setOnClickListener(v -> { select(idx); step(idx, +1); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); });
        r.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(40)));

        r.setOnClickListener(v -> select(idx));
        values[idx] = value;
        dots[idx] = d;
        return r;
    }

    private void select(int idx) {
        crownRow = idx;
        crownAcc = 0;
        markRow();
    }

    /** La fila que mueve la corona lleva un borde de acento. */
    private void markRow() {
        for (int i = 0; i < rows.length; i++) rows[i].setBackground(rowBg(i == crownRow));
    }

    private GradientDrawable rowBg(boolean selected) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ROW);
        g.setCornerRadius(dp(30));
        if (selected) g.setStroke(dp(2), ACCENT);
        return g;
    }

    // ---------- cambios ----------

    /** Un paso arriba o abajo; para el dimmer, + es más oscuro. */
    private void step(int idx, int delta) {
        if (total < 0 && idx != VOL_ROW) { send("leer"); return; }
        if (idx == VOL_ROW) {
            if (volMax <= 0) return;
            int v = clamp(vol + delta, 0, volMax);
            if (v == vol) return;
            vol = v;
            render();
            queue(PREFIX[VOL_ROW] + v);
        } else if (idx == BRIGHT_ROW) {
            int b = clamp(bright + delta, 0, BRIGHT_MAX);
            if (b == bright) return;
            bright = b;
            render();
            queue("bri=" + b);
        } else {
            int l = clamp(level + delta, 0, total - 1);
            if (l == level) return;
            level = l;
            render();
            queue("dim=" + l);
        }
    }

    private boolean crown(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return false;
        // Girar en sentido horario = subir (más brillo / más oscuro)
        crownAcc += -e.getAxisValue(MotionEvent.AXIS_SCROLL);
        int steps = (int) crownAcc;
        if (steps != 0) {
            crownAcc -= steps;
            step(crownRow, steps > 0 ? 1 : -1);
            getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        return true;
    }

    /** Agrupa los cambios rápidos (corona, varios toques) y manda solo el último valor. */
    private String pending;
    private final Runnable flush = () -> { if (pending != null) { send(pending); pending = null; } };

    private void queue(String cmd) {
        if (pending != null && !pending.regionMatches(0, cmd, 0, 4)) send(pending); // el otro control no se pierde
        pending = cmd;
        main.removeCallbacks(flush);
        main.postDelayed(flush, SEND_DELAY_MS);
    }

    // ---------- teléfono ----------

    private void send(String cmd) {
        byte[] data = cmd.getBytes(StandardCharsets.UTF_8);
        if (!waiting) { waiting = true; main.postDelayed(noReply, REPLY_TIMEOUT_MS); }
        Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener((List<Node> nodes) -> {
            if (nodes.isEmpty()) {
                main.removeCallbacks(noReply);
                waiting = false;
                showStatus("Sin teléfono", ERR);
                return;
            }
            for (Node n : nodes) Wearable.getMessageClient(this).sendMessage(n.getId(), CMD, data);
        }).addOnFailureListener(ex -> showStatus("Sin teléfono", ERR));
    }

    @Override public void onMessageReceived(MessageEvent e) {
        if (!STATE.equals(e.getPath())) return;
        String[] p = new String(e.getData(), StandardCharsets.UTF_8).split(";", 7);
        main.post(() -> {
            main.removeCallbacks(noReply);
            waiting = false;
            String err = p.length > 3 ? p[3] : "";
            int t = num(p, 0);
            if (pending == null || !pending.startsWith("vol=")) vol = num(p, 5);
            volMax = num(p, 6);
            if (t <= 0) {
                total = -1;
                render();
                // Pantalla redonda: el texto largo del teléfono no entra arriba; solo «Sin lentes» o «Falta permiso»
                boolean perm = err.toLowerCase().contains("permiso");
                showStatus(perm ? "Falta permiso" : "Sin lentes", perm ? ERR : DIM);
                return;
            }
            total = t;
            // Si hay un cambio sin mandar todavía, se respeta lo que el usuario está eligiendo
            if (pending == null) { level = num(p, 1); bright = num(p, 2); }
            screenOff = num(p, 4) == 1;
            render();
            showStatus(!err.isEmpty() ? "Error" : screenOff ? "Imagen apagada" : "Conectados", err.isEmpty() ? DIM : ERR);
        });
    }

    // ---------- pantalla ----------

    private void render() {
        boolean on = total > 0;
        boolean hasVol = volMax > 0 && vol >= 0;
        // Sin dato la fila queda vacía (el «—» se veía mal); el estado de arriba dice el motivo
        values[DIM_ROW].setText(on ? levelName(level, total) : "");
        values[BRIGHT_ROW].setText(on && bright >= 0 ? bright + " de " + BRIGHT_MAX : "");
        values[VOL_ROW].setText(hasVol ? Math.round(100f * vol / volMax) + " %" : "");
        dots[DIM_ROW].set(on ? total : 0, level);
        dots[BRIGHT_ROW].set(on && bright >= 0 ? BRIGHT_MAX + 1 : 0, bright);
        // Volumen: barra de 0 a 100 en vez de puntos (el teléfono tiene 15 o más pasos)
        dots[VOL_ROW].set(hasVol ? 11 : 0, hasVol ? Math.round(10f * vol / volMax) : -1);
        rows[DIM_ROW].setAlpha(on ? 1f : 0.45f);
        rows[BRIGHT_ROW].setAlpha(on ? 1f : 0.45f);
        rows[VOL_ROW].setAlpha(hasVol ? 1f : 0.45f);
        screenBtn.setText(screenOff ? "Prender imagen" : "Apagar imagen");
        screenBtn.setPadding(dp(12), 0, dp(12), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(screenOff ? ACCENT : BTN);
        g.setCornerRadius(dp(18));
        screenBtn.setBackground(g);
        screenBtn.setAlpha(on ? 1f : 0.45f);
    }

    private void showStatus(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
    }

    /** Mismos nombres que en el teléfono. */
    private static String levelName(int level, int total) {
        if (level < 0) return "";
        if (total <= 1) return "Nivel " + level;
        if (level == 0) return "Claro";
        if (level == total - 1) return "Oscuro";
        return "Medio " + level;
    }

    private TextView roundButton(String label) {
        TextView b = text(label, 24, TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(BTN);
        b.setBackground(g);
        b.setClickable(true);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static int num(String[] p, int i) {
        try { return Integer.parseInt(p[i].trim()); } catch (Exception e) { return -1; }
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
