package ar.t1000.xrealdim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Pastilla flotante en cada pantalla (también la de DeX): con el puntero encima, la rueda del mouse
 * oscurece (hacia arriba) o aclara (hacia abajo) el dimmer. Un clic pasa al nivel siguiente;
 * se puede arrastrar para cambiarla de lugar.
 */
public class WheelService extends Service implements DisplayManager.DisplayListener {
    static final String CHANNEL = "pastilla";
    private static final int BG = 0xE61B2128, TEXT = 0xFFE8ECF0, BORDER = 0xFF4FA3E0;

    static boolean running;

    private final SparseArray<Pill> pills = new SparseArray<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private DisplayManager dm;
    private SharedPreferences prefs;
    private String label = "Dimmer";

    private final class Pill {
        WindowManager wm;
        TextView view;
        WindowManager.LayoutParams lp;
        String key;
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        prefs = getSharedPreferences("pastilla", MODE_PRIVATE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Pastilla del dimmer", NotificationManager.IMPORTANCE_MIN));
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_dim)
                .setContentTitle("Dimmer XREAL")
                .setContentText("Rueda del mouse sobre la pastilla: arriba oscurece, abajo aclara")
                .setContentIntent(pi).setOngoing(true).build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);

        dm = getSystemService(DisplayManager.class);
        dm.registerDisplayListener(this, main);
        Dimmer.watcher = s -> {
            if (s.total > 0 && s.level >= 0) setLabel(Dimmer.name(s.level, s.total));
            else if (s.missing) setLabel("Sin lentes");
            else if (s.needsPermission) setLabel("Sin permiso");
        };
        for (Display d : dm.getDisplays()) onDisplayAdded(d.getDisplayId());
        Dimmer.run(this, Dimmer.READ, null);
    }

    @Override public void onDestroy() {
        running = false;
        Dimmer.watcher = null;
        dm.unregisterDisplayListener(this);
        for (int i = 0; i < pills.size(); i++) remove(pills.valueAt(i));
        pills.clear();
        super.onDestroy();
    }

    private void setLabel(String s) {
        label = s;
        for (int i = 0; i < pills.size(); i++) pills.valueAt(i).view.setText("◐  " + s);
    }

    @Override public void onDisplayAdded(int id) {
        Display d = dm.getDisplay(id);
        if (d == null || pills.get(id) != null || (d.getFlags() & Display.FLAG_PRIVATE) != 0) return;
        if (!Settings.canDrawOverlays(this)) return;
        Context wc = createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        Pill p = new Pill();
        p.wm = wc.getSystemService(WindowManager.class);
        p.key = id == Display.DEFAULT_DISPLAY ? "telefono" : "externa";
        p.view = makeView(wc, p);
        p.lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.lp.gravity = Gravity.TOP | Gravity.START;
        p.lp.x = prefs.getInt(p.key + "_x", dp(24));
        p.lp.y = prefs.getInt(p.key + "_y", dp(120));
        try {
            p.wm.addView(p.view, p.lp);
            pills.put(id, p);
        } catch (Exception ignored) {}
    }

    @Override public void onDisplayRemoved(int id) {
        Pill p = pills.get(id);
        if (p != null) { remove(p); pills.remove(id); }
    }

    @Override public void onDisplayChanged(int id) {}

    private void remove(Pill p) {
        try { p.wm.removeViewImmediate(p.view); } catch (Exception ignored) {}
    }

    private TextView makeView(Context c, Pill p) {
        TextView t = new TextView(c);
        t.setText("◐  " + label);
        t.setTextColor(TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG);
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), BORDER);
        t.setBackground(g);

        t.setOnGenericMotionListener((v, e) -> {
            if (e.getAction() != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return false;
            float dy = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (dy > 0) Dimmer.run(this, Dimmer.DARKER, null);
            else if (dy < 0) Dimmer.run(this, Dimmer.LIGHTER, null);
            return true;
        });

        final float[] start = new float[4];
        final boolean[] moved = { false };
        t.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX(); start[1] = e.getRawY(); start[2] = p.lp.x; start[3] = p.lp.y;
                    moved[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    if (Math.abs(dx) + Math.abs(dy) > dp(6)) moved[0] = true;
                    if (moved[0]) {
                        p.lp.x = (int) (start[2] + dx);
                        p.lp.y = (int) (start[3] + dy);
                        try { p.wm.updateViewLayout(v, p.lp); } catch (Exception ignored) {}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved[0]) prefs.edit().putInt(p.key + "_x", p.lp.x).putInt(p.key + "_y", p.lp.y).apply();
                    else Dimmer.run(this, Dimmer.NEXT, null);
                    return true;
            }
            return false;
        });
        return t;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
