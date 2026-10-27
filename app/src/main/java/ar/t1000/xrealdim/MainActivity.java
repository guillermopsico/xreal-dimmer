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
            ACCENT = 0xFF4FA3E0, ERR = 0xFFE07A5F, BTN = 0xFF2A323C;

    private TextView status, detail, diag;
    private Button wheel, screenBtn;
    private LinearLayout levels, brightBox, brightBtns;
    private TextView brightValue, infoText, tempLine;
    /** Últimas temperaturas que llegaron (se muestran arriba aunque la lectura siguiente no traiga avisos). */
    private int temp1 = XrealMcu.NO_TEMP, temp2 = XrealMcu.NO_TEMP;
    private LinearLayout combos;
    private android.widget.Switch autoSw;
    /** Último estado leído: «Guardar» copia de acá el nivel y el brillo actuales. */
    private Dimmer.State last;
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
        tempLine = text("", 14, DIM, false);
        tempLine.setVisibility(View.GONE);
        card.addView(tempLine, lp(dp(6)));
        root.addView(card, lp(dp(20)));

        levels = new LinearLayout(this);
        levels.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(levels, lp(dp(16)));

        screenBtn = fit(button("", false), 1);
        screenBtn.setOnClickListener(v -> toggleBlack());
        screenBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        sl.topMargin = dp(8);
        root.addView(screenBtn, sl);

        brightBox = card();
        brightBox.addView(text("Brillo de la imagen", 14, DIM, false));
        brightValue = text("", 20, TEXT, true);
        brightBox.addView(brightValue);
        brightBtns = new LinearLayout(this);
        brightBox.addView(brightBtns, lp(dp(12)));
        LinearLayout row = new LinearLayout(this);
        Button less = fit(inCard(button("− Menos brillo", false)), 1);
        less.setOnClickListener(v -> setBright(Dimmer.DIMMER));
        row.addView(less, new LinearLayout.LayoutParams(0, dp(52), 1));
        Button more = fit(inCard(button("Más brillo +", false)), 1);
        more.setOnClickListener(v -> setBright(Dimmer.BRIGHTER));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, dp(52), 1);
        ml.leftMargin = dp(8);
        row.addView(more, ml);
        brightBox.addView(row, lp(dp(8)));
        brightBox.setVisibility(View.GONE);
        root.addView(brightBox, lp(dp(16)));

        LinearLayout comboBox = card();
        comboBox.addView(text("Combinaciones", 14, DIM, false));
        combos = new LinearLayout(this);
        combos.setOrientation(LinearLayout.VERTICAL);
        comboBox.addView(combos, lp(dp(8)));
        autoSw = new android.widget.Switch(this);
        autoSw.setText("Poner la última al conectar los lentes");
        autoSw.setTextColor(TEXT);
        autoSw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        autoSw.setChecked(Combos.auto(this));
        int[][] st = { { android.R.attr.state_checked }, {} };
        autoSw.setThumbTintList(new android.content.res.ColorStateList(st, new int[] { ACCENT, 0xFF8A96A3 }));
        autoSw.setTrackTintList(new android.content.res.ColorStateList(st, new int[] { 0x804FA3E0, 0xFF3A434E }));
        autoSw.setOnCheckedChangeListener((v, on) -> Combos.setAuto(this, on));
        comboBox.addView(autoSw, lp(dp(12)));
        comboBox.addView(text("Tocar el nombre aplica la combinación. «Guardar» la reemplaza por el dimmer y el brillo actuales; "
                + "mantener apretado el nombre lo cambia.", 12, DIM, false), lp(dp(8)));
        root.addView(comboBox, lp(dp(16)));
        showCombos();

        LinearLayout infoBox = card();
        infoBox.addView(text("Datos de los lentes", 14, DIM, false));
        infoText = text("Leyendo…", 14, TEXT, false);
        infoBox.addView(infoText, lp(dp(6)));
        Button readInfo = inCard(button("Leer datos", false));
        readInfo.setOnClickListener(v -> readInfo());
        infoBox.addView(readInfo, lp(dp(10)));
        root.addView(infoBox, lp(dp(16)));

        Button again = button("Leer de nuevo", false);
        again.setOnClickListener(v -> refresh(Dimmer.READ));
        root.addView(again, lp(dp(16)));

        Button tile = button("Agregar el acceso al panel rápido", false);
        tile.setOnClickListener(v -> addTile());
        root.addView(tile, lp(dp(8)));

        wheel = button("", false);
        wheel.setOnClickListener(v -> toggleWheel());
        root.addView(wheel, lp(dp(8)));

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
        if (b == null) attached(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        attached(i);
    }

    /** Abierta por Android al conectar los lentes: acá ya hay permiso, así que se pone la última combinación. */
    private void attached(Intent i) {
        if (i != null && UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(i.getAction())) Combos.applyLast(this, this::show);
    }

    private void showCombos() {
        combos.removeAllViews();
        int total = last != null ? last.total : -1;
        int sel = Combos.last(this);
        for (int i = 0; i < Combos.COUNT; i++) {
            final int k = i;
            Combos.Combo c = Combos.get(this, i);
            LinearLayout row = new LinearLayout(this);
            Button use = button(c.name + "\n" + Combos.describe(c, total), i == sel);
            if (i != sel) inCard(use);
            use.setPadding(dp(8), dp(10), dp(8), dp(10));
            use.setMinHeight(dp(64));
            use.setOnClickListener(v -> Combos.apply(this, k, st -> { show(st); showCombos(); }));
            use.setOnLongClickListener(v -> { renameCombo(k); return true; });
            row.addView(use, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            Button save = fit(inCard(button("Guardar", false)), 1);
            save.setOnClickListener(v -> saveCombo(k));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.MATCH_PARENT);
            sl.leftMargin = dp(8);
            row.addView(save, sl);
            LinearLayout.LayoutParams rl = lp(i > 0 ? dp(8) : 0);
            combos.addView(row, rl);
        }
    }

    private void saveCombo(int i) {
        if (last == null || last.level < 0 || last.bright < 0) { detail.setText("Conectar los lentes para guardar el dimmer y el brillo actuales."); return; }
        int level = last.total > 0 && last.level >= last.total - 1 ? Combos.DARKEST : last.level;
        Combos.save(this, i, level, last.bright);
        showCombos();
    }

    private void renameCombo(int i) {
        android.widget.EditText in = new android.widget.EditText(this);
        in.setText(Combos.get(this, i).name);
        in.setSelectAllOnFocus(true);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Nombre de la combinación")
                .setView(in)
                .setPositiveButton("Guardar", (d, w) -> {
                    String n = in.getText().toString().trim();
                    if (!n.isEmpty()) { Combos.rename(this, i, n); showCombos(); }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void readInfo() {
        infoText.setText("Leyendo…");
        Dimmer.info(this, s -> {
            show(s);
            if (s.serial == null && s.version == null) { infoText.setText(s.error != null ? s.error : "No se pudieron leer los datos"); return; }
            StringBuilder t = new StringBuilder();
            t.append("Número de serie: ").append(s.serial == null ? "—" : s.serial);
            t.append("\nFirmware: ").append(s.version == null ? "—" : s.version);
            if (s.error != null) t.append("\n").append(s.error);
            t.append("\n\nTemperatura: los lentes la mandan solos cada 20 segundos, medida por dos sensores de la patilla izquierda. "
                    + "Si el sensor A llega a 53 °C o el B a 43 °C, los lentes apagan la imagen hasta enfriarse.");
            infoText.setText(t);
        });
    }

    private final android.os.Handler ticks = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean listening;

    /** Mientras la pantalla está a la vista escucha la temperatura en tramos de 1 s, con pausas para los toques. */
    private void listenLoop() {
        if (!listening) return;
        Dimmer.listen(this, s -> {
            if (s.missing) temp1 = temp2 = XrealMcu.NO_TEMP;
            if (s.temp1 != XrealMcu.NO_TEMP) temp1 = s.temp1;
            if (s.temp2 != XrealMcu.NO_TEMP) temp2 = s.temp2;
            showTemp();
            if (!s.tempRaw.isEmpty()) tempRaw = s.tempRaw;
            ticks.postDelayed(this::listenLoop, s.missing ? 3000 : 300);
        });
    }

    private String tempRaw = "";

    private void showTemp() {
        boolean has = temp1 != XrealMcu.NO_TEMP || temp2 != XrealMcu.NO_TEMP;
        boolean connected = last != null && last.total > 0;
        tempLine.setVisibility(has || connected ? View.VISIBLE : View.GONE);
        tempLine.setText(has ? "Temperatura: sensor A " + temp(temp1) + " · sensor B " + temp(temp2)
                : "Temperatura: esperando el aviso de los lentes (llega cada 20 s)…");
    }

    private static String temp(int t) { return t == XrealMcu.NO_TEMP ? "—" : t + " °C"; }

    @Override protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(Dimmer.ACTION_PERMISSION);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(usb, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(usb, f);
        Black.changed = () -> { if (last != null) show(last); };
        refresh(Dimmer.READ);
        readInfo();
        listening = true;
        ticks.removeCallbacksAndMessages(null);
        listenLoop();
        wheel.setText(WheelService.running ? "Quitar la pastilla de la rueda del mouse" : "Mostrar la pastilla para la rueda del mouse");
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

    /** Tapa o destapa la imagen de los lentes con la capa negra (ver Black). */
    private void toggleBlack() {
        if (Black.showing()) { Black.hide(); return; }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            detail.setText("Dar el permiso «Mostrar sobre otras apps» y volver.");
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        String err = Black.show(this);
        if (err != null) detail.setText(err);
        if (last != null) show(last);
    }

    /**
     * Los lentes traen micrófono: sin el permiso de micrófono Android oculta la casilla
     * «Abrir siempre» y el permiso USB se pierde al desconectarlos. Con él, queda fijo.
     */
    private void askUsb() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0)
            requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, 2);
        else Dimmer.requestPermission(this);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 2) Dimmer.requestPermission(this);
    }

    @Override protected void onPause() {
        super.onPause();
        Black.changed = null;
        unregisterReceiver(usb);
        listening = false;
        ticks.removeCallbacksAndMessages(null);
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

    /** El brillo no usa «busy»: el hilo único aplica los toques seguidos en orden. */
    private void setBright(int op) {
        Dimmer.bright(this, op, this::show);
    }

    private void show(Dimmer.State s) {
        int oldTotal = last != null ? last.total : -1;
        last = s;
        if (s.temp1 != XrealMcu.NO_TEMP) temp1 = s.temp1;
        if (s.temp2 != XrealMcu.NO_TEMP) temp2 = s.temp2;
        if (s.missing) temp1 = temp2 = XrealMcu.NO_TEMP;
        showTemp();
        if (s.total != oldTotal) showCombos();
        if (s.bright >= 0) {
            brightBox.setVisibility(View.VISIBLE);
            brightValue.setText(Dimmer.brightName(s.bright));
            brightBtns.removeAllViews();
            for (int i = 0; i <= XrealMcu.BRIGHT_MAX; i++) {
                final int b = i;
                Button btn = fit(button(String.valueOf(i), i == s.bright), 1);
                if (i != s.bright) inCard(btn);
                btn.setOnClickListener(v -> setBright(b));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(48), 1);
                if (i > 0) l.leftMargin = dp(4);
                brightBtns.addView(btn, l);
            }
        } else if (s.total < 0) {
            brightBox.setVisibility(View.GONE);
        }
        boolean connected = s.total > 0;
        screenBtn.setVisibility(connected ? View.VISIBLE : View.GONE);
        if (connected) {
            screenBtn.setText(Black.showing() ? "Prender la imagen de los lentes" : "Apagar la imagen de los lentes");
            // Apagada: botón de acento, para que se note que hay que prenderla
            GradientDrawable g = new GradientDrawable();
            g.setColor(Black.showing() ? ACCENT : CARD);
            g.setCornerRadius(dp(14));
            screenBtn.setBackground(g);
            screenBtn.setTextColor(Black.showing() ? Color.WHITE : TEXT);
        }
        levels.removeAllViews();
        if (s.needsPermission) {
            status.setText("Lentes conectados");
            status.setTextColor(TEXT);
            detail.setText("Hace falta el permiso para controlarlos.");
            Button p = button("Dar permiso", true);
            p.setOnClickListener(v -> askUsb());
            levels.addView(p, new LinearLayout.LayoutParams(0, dp(52), 1));
        } else if (s.error != null && s.total < 0) {
            status.setText(s.missing ? "Sin lentes" : "No se pudo leer el dimmer");
            status.setTextColor(s.missing ? TEXT : ERR);
            detail.setText(s.error);
        } else {
            status.setText(Dimmer.name(s.level, s.total));
            status.setTextColor(TEXT);
            detail.setText(s.error != null ? s.error : Black.showing() ? "Imagen apagada" : "Nivel " + s.level + " de " + (s.total - 1) + " (" + s.total + " niveles)");
            detail.setTextColor(s.error != null ? ERR : DIM);
            for (int i = 0; i < s.total; i++) {
                final int lv = i;
                Button btn = fit(button(Dimmer.name(i, s.total), i == s.level), 1);
                btn.setOnClickListener(v -> refresh(lv));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(56), 1);
                if (i > 0) l.leftMargin = dp(8);
                levels.addView(btn, l);
            }
        }
        diag.setText((s.tx.isEmpty() ? "" : "Último envío:   " + s.tx + "\nÚltima respuesta: " + s.rx)
                + (tempRaw.isEmpty() ? "" : "\nÚltimo aviso de temperatura: " + tempRaw));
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

    /** Botón dentro de una tarjeta: fondo más claro para que se distinga de la tarjeta. */
    private Button inCard(Button b) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(BTN);
        g.setCornerRadius(dp(14));
        b.setBackground(g);
        return b;
    }

    /** Botón de alto fijo: achica la letra hasta que el texto entre en esas líneas (con la letra grande del sistema se cortaba). */
    private Button fit(Button b, int lines) {
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMaxLines(lines);
        b.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, TypedValue.COMPLEX_UNIT_SP);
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
