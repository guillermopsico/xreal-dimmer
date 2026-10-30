package ar.t1000.xrealdim;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * «Apagar la imagen»: una capa negra que tapa toda la pantalla de los lentes (en OLED el negro no da luz).
 * Los lentes no se pueden apagar por USB: el comando 0x72 corta la imagen, pero el firmware la vuelve a
 * prender sola mientras llegue video (ver el skill xreal-firmware). Se saca tocándola, con cualquier tecla
 * o con hide(). Usa el permiso «Mostrar sobre otras apps», así también funciona desde el reloj.
 * Mientras está puesta, el dimmer pasa a claro (nivel 0) para ver el entorno; al sacarla vuelve al nivel anterior.
 */
final class Black {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static View view;
    private static WindowManager wm;
    private static Context app;
    /** Nivel del dimmer antes de tapar la imagen (-1: no se sabe o no había lentes). */
    private static int dimBefore = -1;

    static boolean showing() { return view != null; }

    /**
     * Pone la capa en la pantalla de los lentes; devuelve el error, o null si quedó puesta.
     * Siempre en el hilo principal: desde el reloj llega por otro hilo, y una vista creada ahí no se puede
     * sacar después desde el principal (Android lo rechaza y la imagen quedaba negra para siempre).
     */
    static String show(Context ctx) {
        if (Looper.myLooper() == Looper.getMainLooper()) return showMain(ctx);
        String[] err = {"No respondió la app"};
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        MAIN.post(() -> { err[0] = showMain(ctx); done.countDown(); });
        try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return err[0];
    }

    private static String showMain(Context ctx) {
        if (view != null) return null;
        app = ctx.getApplicationContext();
        if (!android.provider.Settings.canDrawOverlays(ctx)) return "Falta el permiso «Mostrar sobre otras apps»";
        Display d = glasses(ctx);
        if (d == null) return "No hay imagen en los lentes";
        Context dc = ctx.getApplicationContext().createDisplayContext(d)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        wm = dc.getSystemService(WindowManager.class);
        View v = new View(dc) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getAction() == KeyEvent.ACTION_UP) hide();
                return true;
            }
        };
        v.setBackgroundColor(Color.BLACK);
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        // Con foco en modo táctil el primer toque solo daría el foco: se saca al levantar el dedo
        v.setOnTouchListener((x, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_UP) hide();
            return true;
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.OPAQUE);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        try {
            wm.addView(v, lp);
        } catch (RuntimeException e) {
            return "No se pudo tapar la imagen: " + e.getMessage();
        }
        view = v;
        v.requestFocus();
        Dimmer.run(app, 0, s -> dimBefore = s.total > 0 ? s.prevLevel : -1);
        Widget.draw(app);
        return null;
    }

    static void hide() {
        MAIN.post(() -> {
            if (view == null) return;
            try { wm.removeViewImmediate(view); }
            catch (RuntimeException e) { android.util.Log.w("XrealDim", "No se pudo sacar la capa negra", e); }
            view = null;
            // Vuelve al nivel de antes; queda en la cola del dimmer antes que cualquier lectura posterior
            if (dimBefore > 0) Dimmer.run(app, dimBefore, null);
            dimBefore = -1;
            if (changed != null) changed.run();
            Widget.draw(app);
        });
    }

    /** Aviso para la pantalla de la app cuando la capa se saca tocándola. */
    static Runnable changed;

    /** La pantalla de los lentes: la de presentación (externa), o cualquiera que no sea la del teléfono. */
    private static Display glasses(Context ctx) {
        DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        Display[] p = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        if (p.length > 0) return p[0];
        for (Display d : dm.getDisplays()) if (d.getDisplayId() != Display.DEFAULT_DISPLAY) return d;
        return null;
    }
}
