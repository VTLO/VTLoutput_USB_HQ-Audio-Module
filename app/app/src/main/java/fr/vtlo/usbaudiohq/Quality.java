package fr.vtlo.usbaudiohq;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure helpers: classify the live USB output stream and draw the dotted wave. */
final class Quality {
    static final Pattern LIVE = Pattern.compile("LIVE\\s+format=(\\S+)\\s+channels=(\\d+)\\s+rate=(\\d+)");
    static final int STANDARD = 1, CD = 2, HIRES = 3;

    int rate, bits, channels;
    String format = "";
    boolean live;

    static Quality parse(String out) {
        Quality q = new Quality();
        if (out == null) return q;
        Matcher m = LIVE.matcher(out);
        if (!m.find()) return q;
        q.live = true;
        q.format = m.group(1);
        q.channels = Integer.parseInt(m.group(2));
        q.rate = Integer.parseInt(m.group(3));
        q.bits = bitsOf(q.format);
        return q;
    }

    static int bitsOf(String fmt) {
        Matcher m = Pattern.compile("(?:^|[^0-9])(8|16|24|32)").matcher(fmt == null ? "" : fmt);
        if (!m.find()) return 16;
        int b = Integer.parseInt(m.group(1));
        if (fmt.toUpperCase(java.util.Locale.US).contains("FLOAT")) return 32;
        return b;
    }

    /** 0 = no stream, else STANDARD / CD / HIRES (based on the stream Android sends to the DAC). */
    int tier() {
        if (!live) return 0;
        if (bits >= 24 || rate > 48000) return HIRES;
        if (rate == 44100) return CD;
        return STANDARD;
    }

    String headline() {
        switch (tier()) {
            case HIRES: return "Hi-Res " + bits + "-bit / " + khz() + " kHz";
            case CD: return "CD quality " + bits + "-bit / 44.1 kHz";
            case STANDARD: return "Standard " + bits + "-bit / " + khz() + " kHz";
            default: return "Idle - play something";
        }
    }

    String khz() {
        return rate % 1000 == 0 ? String.valueOf(rate / 1000) : String.format(java.util.Locale.US, "%.1f", rate / 1000.0);
    }

    /** Dotted orange sine; dot spacing shrinks as the sample rate goes up. */
    static void drawWave(Canvas c, int w, int h, int rate, float phase, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float step = rate <= 0 ? 12f : Math.max(6f, 16f - (float) (Math.log(Math.max(rate, 8000) / 8000.0) / Math.log(2)) * 2.2f);
        float amp = h * 0.36f, mid = h / 2f;
        for (float x = 0; x < w; x += step) {
            double t = x / (double) w;
            float env = (float) Math.sin(Math.PI * t);
            float y = mid + (float) Math.sin(t * Math.PI * 4 + phase) * amp * (0.35f + 0.65f * env);
            p.setAlpha((int) (90 + 165 * env));
            c.drawCircle(x, y, 1.4f + 1.2f * env, p);
        }
    }

    static Bitmap waveBitmap(int w, int h, int rate, int color) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        drawWave(new Canvas(b), w, h, rate, 0f, color);
        return b;
    }
}
