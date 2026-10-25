package ar.t1000.xrealdim;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.service.quicksettings.TileService;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int BG = 0xFF101418, CARD = 0xFF1B2128, TEXT = 0xFFE8ECF0, DIM = 0xFF8A96A3,
            ACCENT = 0xFF4FA3E0, ERR = 0xFFE07A5F;

    private TextView status, detail, diag;
    private LinearLayout levels;
    private boolean busy;

    private final BroadcastReceiver usb = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { refresh(Dimmer.READ); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(28), pad, pad);

        root.addView(text("Dimmer XREAL", 24, TEXT, true));
        root.addView(text("Oscurecimiento electrocrómico de los Air 2 Pro", 14, DIM, false));

        LinearLayout card = card();
        status = text("Buscando lentes…", 20, TEXT, true);
        detail = text("", 14, DIM, false);
        card.addView(status);
        card.addView(detail);
        root.addView(card, lp(dp(20)));

        levels = new LinearLayout(this);
        levels.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(levels, lp(dp(16)));

        Button again = button("Leer de nuevo", false);
        again.setOnClickListener(v -> refresh(Dimmer.READ));
        root.addView(again, lp(dp(16)));

        Button tile = button("Agregar el acceso al panel rápido", false);
        tile.setOnClickListener(v -> addTile());
        root.addView(tile, lp(dp(8)));

        TextView help = text("El acceso del panel rápido abre una barra para elegir el nivel sin salir del menú, como la del brillo. "
                + "Si al conectar los lentes Android pregunta qué app abrir, elegir «Dimmer XREAL» y marcar «Siempre»: "
                + "así el acceso funciona sin volver a pedir permiso.", 13, DIM, false);
        root.addView(help, lp(dp(16)));

        diag = text("", 11, DIM, false);
        diag.setTypeface(Typeface.MONOSPACE);
        root.addView(diag, lp(dp(16)));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(Dimmer.ACTION_PERMISSION);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usb, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usb, f);
        refresh(Dimmer.READ);
    }

    @Override protected void onPause() {
        super.onPause();
        unregisterReceiver(usb);
    }

    private void refresh(int setTo) {
        if (busy) return;
        busy = true;
        Dimmer.run(this, setTo, s -> {
            busy = false;
            show(s);
            TileService.requestListeningState(this, new ComponentName(this, DimTile.class));
        });
    }

    private void show(Dimmer.State s) {
        levels.removeAllViews();
        if (s.needsPermission) {
            status.setText("Lentes conectados");
            status.setTextColor(TEXT);
            detail.setText("Hace falta el permiso para controlarlos.");
            Button p = button("Dar permiso", true);
            p.setOnClickListener(v -> Dimmer.requestPermission(this));
            levels.addView(p, new LinearLayout.LayoutParams(0, dp(52), 1));
        } else if (s.error != null && s.total < 0) {
            status.setText(s.missing ? "Sin lentes" : "No se pudo leer el dimmer");
            status.setTextColor(s.missing ? TEXT : ERR);
            detail.setText(s.error);
        } else {
            status.setText(Dimmer.name(s.level, s.total));
            status.setTextColor(TEXT);
            detail.setText(s.error != null ? s.error : "Nivel " + s.level + " de " + (s.total - 1) + " (" + s.total + " niveles)");
            detail.setTextColor(s.error != null ? ERR : DIM);
            for (int i = 0; i < s.total; i++) {
                final int lv = i;
                Button btn = button(Dimmer.name(i, s.total), i == s.level);
                btn.setOnClickListener(v -> refresh(lv));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(56), 1);
                if (i > 0) l.leftMargin = dp(8);
                levels.addView(btn, l);
            }
        }
        diag.setText(s.tx.isEmpty() ? "" : "Último envío:   " + s.tx + "\nÚltima respuesta: " + s.rx);
    }

    private void addTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            sbm.requestAddTileService(new ComponentName(this, DimTile.class), "Dimmer XREAL",
                    Icon.createWithResource(this, R.drawable.ic_dim), getMainExecutor(), r -> {});
        } else {
            detail.setText("Agregarlo a mano: editar el panel rápido y arrastrar «Dimmer XREAL».");
        }
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        return c;
    }

    private Button button(String label, boolean selected) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(selected ? Color.WHITE : TEXT);
        GradientDrawable g = new GradientDrawable();
        g.setColor(selected ? ACCENT : CARD);
        g.setCornerRadius(dp(14));
        b.setBackground(g);
        b.setStateListAnimator(null);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START);
        return t;
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        l.topMargin = top;
        return l;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
