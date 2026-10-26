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
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int BG = 0xFF101418, CARD = 0xFF1B2128, TEXT = 0xFFE8ECF0, DIM = 0xFF8A96A3,
            ACCENT = 0xFF4FA3E0, ERR = 0xFFE07A5F;

    private TextView status, detail, diag;
    private Button wheel, keyBtn;
    private TextView accState;
    private LinearLayout levels, brightBox;
    private TextView brightValue;
    private SeekBar brightBar;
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
        root.addView(text("Oscurecimiento electrocrómico y brillo de la imagen de los Air 2 Pro", 14, DIM, false));

        LinearLayout card = card();
        status = text("Buscando lentes…", 20, TEXT, true);
        detail = text("", 14, DIM, false);
        card.addView(status);
        card.addView(detail);
        root.addView(card, lp(dp(20)));

        levels = new LinearLayout(this);
        levels.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(levels, lp(dp(16)));

        brightBox = card();
        brightBox.addView(text("Brillo de la imagen", 14, DIM, false));
        brightValue = text("", 20, TEXT, true);
        brightBox.addView(brightValue);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button less = button("−", false);
        less.setOnClickListener(v -> setBright(Dimmer.DIMMER));
        row.addView(less, new LinearLayout.LayoutParams(dp(52), dp(48)));
        brightBar = new SeekBar(this);
        brightBar.setMax(XrealMcu.BRIGHT_MAX);
        brightBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        brightBar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        brightBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                brightValue.setText(Dimmer.brightName(p));
                setBright(p);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        row.addView(brightBar, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button more = button("+", false);
        more.setOnClickListener(v -> setBright(Dimmer.BRIGHTER));
        row.addView(more, new LinearLayout.LayoutParams(dp(52), dp(48)));
        brightBox.addView(row, lp(dp(8)));
        brightBox.setVisibility(View.GONE);
        root.addView(brightBox, lp(dp(16)));

        Button again = button("Leer de nuevo", false);
        again.setOnClickListener(v -> refresh(Dimmer.READ));
        root.addView(again, lp(dp(16)));

        Button tile = button("Agregar el acceso al panel rápido", false);
        tile.setOnClickListener(v -> addTile());
        root.addView(tile, lp(dp(8)));

        wheel = button("", false);
        wheel.setOnClickListener(v -> toggleWheel());
        root.addView(wheel, lp(dp(8)));

        root.addView(text("Tecla + rueda del mouse", 16, TEXT, true), lp(dp(24)));
        accState = text("", 13, DIM, false);
        root.addView(accState, lp(dp(4)));
        keyBtn = button("", false);
        keyBtn.setOnClickListener(v -> chooseKey());
        root.addView(keyBtn, lp(dp(8)));
        Button acc = button("Activar en Accesibilidad", false);
        acc.setOnClickListener(v -> startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(acc, lp(dp(8)));

        root.addView(text("Otras formas", 16, TEXT, true), lp(dp(24)));
        TextView keys = text("Rueda del mouse: activar la pastilla, poner el puntero encima y girar la rueda "
                + "(hacia arriba oscurece, hacia abajo aclara; un clic pasa al nivel siguiente; se arrastra para moverla).\n\n"
                + "Key Mapper, Tasker o adb: acción «Intent» de tipo Broadcast con una de estas acciones:\n"
                + "  ar.t1000.xrealdim.OSCURECER\n  ar.t1000.xrealdim.ACLARAR\n  ar.t1000.xrealdim.SIGUIENTE\n"
                + "  ar.t1000.xrealdim.NIVEL (extra entero «nivel»)\n"
                + "  ar.t1000.xrealdim.BRILLO_MAS\n  ar.t1000.xrealdim.BRILLO_MENOS\n"
                + "  ar.t1000.xrealdim.BRILLO (extra entero «brillo», 0 a " + XrealMcu.BRIGHT_MAX + ")", 13, DIM, false);
        keys.setTextIsSelectable(true);
        root.addView(keys, lp(dp(16)));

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
        showAccess();
        wheel.setText(WheelService.running ? "Quitar la pastilla de la rueda del mouse" : "Mostrar la pastilla para la rueda del mouse");
    }

    private void showAccess() {
        keyBtn.setText("Tecla: " + WheelAccess.NAMES[WheelAccess.choice(this)] + "  (tocar para cambiar)");
        if (!WheelAccess.supported())
            accState.setText("Este teléfono tiene Android " + Build.VERSION.RELEASE + "; hace falta Android 15 o más nuevo para leer la rueda sin bloquearla.");
        else if (WheelAccess.connected)
            accState.setText("Activo: mantener apretada la tecla y girar la rueda en cualquier lugar. Arriba oscurece, abajo aclara.");
        else
            accState.setText("Inactivo. Tocar «Activar en Accesibilidad», entrar en «Apps instaladas» → «Dimmer XREAL: tecla + rueda del mouse» y encenderlo. "
                    + "Si Android dice que es un ajuste restringido: Ajustes → Apps → Dimmer XREAL → menú ⋮ → «Permitir ajustes restringidos».");
    }

    private void chooseKey() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Tecla que se mantiene apretada")
                .setSingleChoiceItems(WheelAccess.NAMES, WheelAccess.choice(this), (d, which) -> {
                    getSharedPreferences(WheelAccess.PREFS, MODE_PRIVATE).edit().putInt(WheelAccess.KEY, which).apply();
                    d.dismiss();
                    showAccess();
                }).show();
    }

    private void toggleWheel() {
        Intent svc = new Intent(this, WheelService.class);
        if (WheelService.running) { stopService(svc); wheel.setText("Mostrar la pastilla para la rueda del mouse"); return; }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            detail.setText("Dar el permiso «Mostrar sobre otras apps» y volver.");
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0)
            requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 1);
        startForegroundService(svc);
        wheel.setText("Quitar la pastilla de la rueda del mouse");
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

    /** El brillo no usa «busy»: el hilo único aplica los cambios en orden mientras se arrastra la barra. */
    private void setBright(int op) {
        Dimmer.bright(this, op, this::show);
    }

    private void show(Dimmer.State s) {
        if (s.bright >= 0) {
            brightBox.setVisibility(View.VISIBLE);
            brightValue.setText(Dimmer.brightName(s.bright));
            if (!brightBar.isPressed()) brightBar.setProgress(s.bright);
        } else if (s.total < 0) {
            brightBox.setVisibility(View.GONE);
        }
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
