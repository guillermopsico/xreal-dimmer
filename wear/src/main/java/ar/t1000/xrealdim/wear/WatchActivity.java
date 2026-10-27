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
 * Control del dimmer y del brillo de los XREAL desde el reloj.
 * Los lentes están enchufados al teléfono: el reloj manda la orden a la app del teléfono
 * (camino /xreal/cmd) y ella contesta con el estado (camino /xreal/estado: "total;nivel;brillo;error;apagada").
 *
 * Dos filas, Dimmer y Brillo, con − y + grandes. La corona ajusta la fila marcada; tocar una fila la marca.
 * La pantalla cambia al instante y se corrige con la respuesta del teléfono.
 * Abajo, un botón apaga o prende la imagen de los lentes.
 */
public class WatchActivity extends Activity implements MessageClient.OnMessageReceivedListener {
    static final String CMD = "/xreal/cmd", STATE = "/xreal/estado";
    private static final int BG = Color.BLACK, ROW = 0xFF161B21, BTN = 0xFF242B33, TEXT = 0xFFE8ECF0,
            DIM = 0xFF8A96A3, ACCENT = 0xFF4FA3E0, ERR = 0xFFE07A5F, DOT_OFF = 0xFF3A434E;
    private static final int BRIGHT_MAX = 8;
    private static final int REPLY_TIMEOUT_MS = 4000, SEND_DELAY_MS = 150;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status, dimValue, brightValue, screenBtn;
    private Dots dimDots, brightDots;
    private LinearLayout dimRow, brightRow;
    private FrameLayout frame;

    /** Estado mostrado. total < 0: todavía no se sabe. */
    private int total = -1, level = -1, bright = -1;
    private boolean screenOff;
    /** Fila que mueve la corona: true = brillo. */
    private boolean crownOnBright = true;
    private float crownAcc;
    private boolean waiting;

    private final Runnable noReply = () -> {
        waiting = false;
        showStatus("El teléfono no responde", ERR);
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
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));

        dimRow = row("Dimmer", false);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(-1, dp(58));
        l1.topMargin = dp(6);
        col.addView(dimRow, l1);

        brightRow = row("Brillo", true);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-1, dp(58));
        l2.topMargin = dp(6);
        col.addView(brightRow, l2);

        screenBtn = text("", 13, TEXT, true);
        screenBtn.setGravity(Gravity.CENTER);
        screenBtn.setClickable(true);
        screenBtn.setOnClickListener(v -> {
            if (total < 0) { send("leer"); return; }
            screenOff = !screenOff;
            render();
            send(screenOff ? "pan=0" : "pan=1");
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        });
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(-2, dp(36));
        l3.topMargin = dp(8);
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

    private LinearLayout row(String title, boolean isBright) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(2), dp(4), dp(2));

        TextView minus = roundButton("−");
        minus.setOnClickListener(v -> { select(isBright); step(isBright, -1); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); });
        r.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        TextView t = text(title, 11, DIM, false);
        t.setGravity(Gravity.CENTER);
        mid.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView value = text("—", 17, TEXT, true);
        value.setGravity(Gravity.CENTER);
        value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(11, 17, 1, TypedValue.COMPLEX_UNIT_SP);
        mid.addView(value, new LinearLayout.LayoutParams(-1, dp(24)));
        Dots dots = new Dots(this, ACCENT, DOT_OFF);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dp(6));
        dl.topMargin = dp(3);
        mid.addView(dots, dl);
        mid.setOnClickListener(v -> select(isBright));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -1, 1);
        ml.leftMargin = ml.rightMargin = dp(6);
        r.addView(mid, ml);

        TextView plus = roundButton("+");
        plus.setOnClickListener(v -> { select(isBright); step(isBright, +1); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); });
        r.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(44)));

        r.setOnClickListener(v -> select(isBright));
        if (isBright) { brightValue = value; brightDots = dots; } else { dimValue = value; dimDots = dots; }
        return r;
    }

    private void select(boolean isBright) {
        crownOnBright = isBright;
        crownAcc = 0;
        markRow();
    }

    /** La fila que mueve la corona lleva un borde de acento. */
    private void markRow() {
        dimRow.setBackground(rowBg(!crownOnBright));
        brightRow.setBackground(rowBg(crownOnBright));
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
    private void step(boolean isBright, int delta) {
        if (total < 0) { send("leer"); return; }
        if (isBright) {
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
            step(crownOnBright, steps > 0 ? 1 : -1);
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
                showStatus("Sin conexión con el teléfono", ERR);
                return;
            }
            for (Node n : nodes) Wearable.getMessageClient(this).sendMessage(n.getId(), CMD, data);
        }).addOnFailureListener(ex -> showStatus("Sin conexión con el teléfono", ERR));
    }

    @Override public void onMessageReceived(MessageEvent e) {
        if (!STATE.equals(e.getPath())) return;
        String[] p = new String(e.getData(), StandardCharsets.UTF_8).split(";", 5);
        main.post(() -> {
            main.removeCallbacks(noReply);
            waiting = false;
            String err = p.length > 3 ? p[3] : "";
            int t = num(p, 0);
            if (t <= 0) {
                total = -1;
                render();
                showStatus(err.isEmpty() ? "Sin lentes" : err, err.isEmpty() ? DIM : ERR);
                return;
            }
            total = t;
            // Si hay un cambio sin mandar todavía, se respeta lo que el usuario está eligiendo
            if (pending == null) { level = num(p, 1); bright = num(p, 2); }
            screenOff = num(p, 4) == 1;
            render();
            showStatus(!err.isEmpty() ? err : screenOff ? "Imagen apagada" : "Lentes conectados", err.isEmpty() ? DIM : ERR);
        });
    }

    // ---------- pantalla ----------

    private void render() {
        boolean on = total > 0;
        dimValue.setText(on ? levelName(level, total) : "—");
        brightValue.setText(on && bright >= 0 ? bright + " de " + BRIGHT_MAX : "—");
        dimDots.set(on ? total : 0, level);
        brightDots.set(on && bright >= 0 ? BRIGHT_MAX + 1 : 0, bright);
        dimRow.setAlpha(on ? 1f : 0.45f);
        brightRow.setAlpha(on ? 1f : 0.45f);
        screenBtn.setText(screenOff ? "Prender imagen" : "Apagar imagen");
        screenBtn.setPadding(dp(16), 0, dp(16), 0);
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
        if (level < 0) return "—";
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
