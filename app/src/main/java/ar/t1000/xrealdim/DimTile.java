package ar.t1000.xrealdim;

import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Acceso del panel rápido: un toque abre una barra deslizante sobre el menú, como la del brillo.
 * Cada posición de la barra es un nivel del dimmer; el cambio se aplica al soltar o al moverla.
 * Debajo van botones para el brillo de la imagen (0 a 8).
 */
public class DimTile extends TileService {
    private static final int CARD = 0xFF1B2128, BTN = 0xFF2A323C, TEXT = 0xFFE8ECF0, DIM = 0xFF8A96A3, ACCENT = 0xFF4FA3E0;

    @Override public void onStartListening() { Dimmer.run(this, Dimmer.READ, this::show); }

    @Override public void onClick() {
        Dimmer.run(this, Dimmer.READ, s -> {
            show(s);
            if (s.needsPermission) openApp();
            else if (s.total > 1 && s.level >= 0) showSlider(s);
        });
    }

    private void showSlider(Dimmer.State s) {
        int pad = dp(22);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(18), pad, dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(24));
        box.setBackground(bg);

        TextView title = new TextView(this);
        title.setText("Dimmer XREAL");
        title.setTextColor(DIM);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        box.addView(title);

        TextView value = new TextView(this);
        value.setText(Dimmer.name(s.level, s.total));
        value.setTextColor(TEXT);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        box.addView(value);

        SeekBar bar = new SeekBar(this);
        bar.setMax(s.total - 1);
        bar.setProgress(s.level);
        bar.setMinHeight(dp(36));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        bl.topMargin = dp(10);
        box.addView(bar, bl);

        LinearLayout ends = new LinearLayout(this);
        ends.addView(label("Claro", Gravity.START), new LinearLayout.LayoutParams(0, -2, 1));
        ends.addView(label("Oscuro", Gravity.END), new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(ends);

        if (s.bright >= 0) addBrightButtons(box, s.bright);

        final int[] applied = { s.level };
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                value.setText(Dimmer.name(p, s.total));
                if (user && p != applied[0]) apply(p);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
            private void apply(int p) {
                applied[0] = p;
                Dimmer.run(DimTile.this, p, r -> {
                    show(r);
                    if (r.error != null) value.setText(r.error);
                });
            }
        });

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(dp(420), getResources().getDisplayMetrics().widthPixels - dp(32)), -2);
        }
        showDialog(d);
    }

    private void addBrightButtons(LinearLayout box, int bright) {
        TextView value = new TextView(this);
        value.setText(Dimmer.brightName(bright));
        value.setTextColor(TEXT);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2);
        vl.topMargin = dp(18);
        box.addView(value, vl);

        LinearLayout row = new LinearLayout(this);
        TextView[] btns = new TextView[XrealMcu.BRIGHT_MAX + 1];
        for (int i = 0; i <= XrealMcu.BRIGHT_MAX; i++) {
            final int b = i;
            TextView t = new TextView(this);
            t.setText(String.valueOf(i));
            t.setGravity(Gravity.CENTER);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setOnClickListener(v -> {
                mark(btns, b);
                value.setText(Dimmer.brightName(b));
                Dimmer.bright(this, b, r -> {
                    if (r.error != null) value.setText(r.error);
                    else if (r.bright >= 0) { mark(btns, r.bright); value.setText(Dimmer.brightName(r.bright)); }
                });
            });
            btns[i] = t;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (i > 0) l.leftMargin = dp(4);
            row.addView(t, l);
        }
        mark(btns, bright);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2);
        rl.topMargin = dp(10);
        box.addView(row, rl);
    }

    /** Resalta el botón del brillo actual. */
    private void mark(TextView[] btns, int sel) {
        for (int i = 0; i < btns.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(i == sel ? ACCENT : BTN);
            g.setCornerRadius(dp(12));
            btns[i].setBackground(g);
            btns[i].setTextColor(i == sel ? Color.WHITE : TEXT);
        }
    }

    private TextView label(String s, int gravity) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(DIM);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setGravity(gravity);
        return t;
    }

    private void show(Dimmer.State s) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setLabel("Dimmer XREAL");
        if (s.total > 0 && s.level >= 0) {
            t.setState(s.level > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setSubtitle(Dimmer.name(s.level, s.total));
        } else if (s.needsPermission) {
            t.setState(Tile.STATE_INACTIVE);
            t.setSubtitle("Tocar para dar permiso");
        } else {
            t.setState(Tile.STATE_UNAVAILABLE);
            t.setSubtitle("Sin lentes");
        }
        t.updateTile();
    }

    @SuppressWarnings("deprecation")
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
