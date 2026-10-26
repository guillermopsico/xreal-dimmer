package ar.t1000.xrealdim.wear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Fila de puntos: los encendidos hasta el valor actual, en el color de acento. */
final class Dots extends View {
    private final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG), off = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int count, value = -1;

    Dots(Context c, int onColor, int offColor) {
        super(c);
        on.setColor(onColor);
        off.setColor(offColor);
    }

    void set(int count, int value) {
        this.count = count;
        this.value = value;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (count <= 0) return;
        float h = getHeight(), r = h / 2f;
        float gap = Math.min(r * 1.4f, (getWidth() - count * 2 * r) / Math.max(count - 1, 1));
        float total = count * 2 * r + (count - 1) * gap;
        float x = (getWidth() - total) / 2f + r;
        for (int i = 0; i < count; i++) {
            c.drawCircle(x, r, r, i <= value ? on : off);
            x += 2 * r + gap;
        }
    }
}
