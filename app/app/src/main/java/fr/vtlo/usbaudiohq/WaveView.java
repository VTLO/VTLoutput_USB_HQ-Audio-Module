package fr.vtlo.usbaudiohq;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** Animated dotted sine wave (the "quality chooser" look). */
final class WaveView extends View {
    int rate = 0;
    float phase = 0f;
    boolean animate = true;

    WaveView(Context c) { super(c); }

    void setRate(int r) { rate = r; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        Quality.drawWave(c, getWidth(), getHeight(), rate, phase, 0xFFFF9A1F);
        if (animate && isShown()) {
            phase += 0.06f;
            postInvalidateDelayed(40);
        }
    }
}
