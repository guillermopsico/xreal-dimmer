package ar.t1000.xrealdim;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.os.Build;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/**
 * Tecla elegida + rueda del mouse en cualquier lugar de la pantalla: arriba oscurece, abajo aclara.
 * Necesita Android 15 (API 35) para observar la rueda sin quitársela a las demás apps.
 */
public class WheelAccess extends AccessibilityService {
    static final String PREFS = "rueda", KEY = "tecla";

    /** Opciones de tecla: nombre visible y códigos que cuentan (izquierda y derecha). */
    static final String[] NAMES = { "Alt", "Ctrl", "Shift", "Windows", "Botón lateral trasero del mouse", "Botón lateral delantero del mouse" };
    static final int[][] CODES = {
            { KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT },
            { KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT },
            { KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT },
            { KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT },
            { KeyEvent.KEYCODE_BACK },
            { KeyEvent.KEYCODE_FORWARD },
    };

    static boolean connected;
    private boolean held, usedWhileHeld;
    private Toast toast;

    static int choice(Context c) { return c.getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY, 0); }

    static boolean supported() { return Build.VERSION.SDK_INT >= 35; }

    @Override protected void onServiceConnected() {
        connected = true;
        if (!supported()) return; // en Android 14 tomar la rueda la bloquearía para las demás apps
        AccessibilityServiceInfo info = getServiceInfo();
        try {
            info.setMotionEventSources(InputDevice.SOURCE_MOUSE);
            AccessibilityServiceInfo.class.getMethod("setObservedMotionEventSources", int.class)
                    .invoke(info, InputDevice.SOURCE_MOUSE);
            setServiceInfo(info);
        } catch (Exception e) {
            info.setMotionEventSources(0);
            setServiceInfo(info);
        }
    }

    @Override public boolean onUnbind(android.content.Intent i) { connected = false; return super.onUnbind(i); }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        int opt = choice(this);
        for (int code : CODES[opt]) {
            if (e.getKeyCode() != code) continue;
            boolean mouseButton = opt >= 4;
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) usedWhileHeld = false;
                held = true;
                return mouseButton; // el botón del mouse no hace «atrás» mientras se usa como tecla
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                held = false;
                // Un toque suelto del botón trasero (sin rueda) sigue funcionando como «atrás»
                if (code == KeyEvent.KEYCODE_BACK && !usedWhileHeld) performGlobalAction(GLOBAL_ACTION_BACK);
                return mouseButton;
            }
        }
        return false;
    }

    @Override public void onMotionEvent(MotionEvent e) {
        if (!held || e.getActionMasked() != MotionEvent.ACTION_SCROLL) return;
        float dy = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (dy == 0) return;
        usedWhileHeld = true;
        Dimmer.run(this, dy > 0 ? Dimmer.DARKER : Dimmer.LIGHTER, s -> {
            String msg = s.total > 0 && s.level >= 0 ? "Dimmer: " + Dimmer.name(s.level, s.total) : "Dimmer XREAL: " + s.error;
            if (toast != null) toast.cancel();
            toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT);
            toast.show();
        });
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override public void onInterrupt() {}
}
