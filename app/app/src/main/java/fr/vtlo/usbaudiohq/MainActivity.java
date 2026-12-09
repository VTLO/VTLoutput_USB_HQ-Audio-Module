package fr.vtlo.usbaudiohq;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One switch: "Apply all". Runs the module's all-in-one script as root and shows its report. */
public class MainActivity extends Activity {
    static final int BG = 0xFF0D0F12, CARD = 0xFF1E1E1E, ACC = 0xFFFF9A1F, TXT = 0xFFEDEDED, SUB = 0xFF9A9A9A;
    static final int MODULE_CODE = 20;

    final ExecutorService io = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    Switch applySwitch;
    TextView stateLine, log;
    FrameLayout splash;
    boolean quiet;      // true while the switch is changed from code
    boolean busy;

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("vtlo", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(24));
        sv.addView(root);

        root.addView(buildHero(), new LinearLayout.LayoutParams(-1, dp(104)));

        LinearLayout c1 = panel(root);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text("Apply all", 20, TXT, true));
        stateLine = text("Off", 12, SUB, false);
        labels.addView(stateLine);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        applySwitch = new Switch(this);
        applySwitch.setScaleX(1.4f);
        applySwitch.setScaleY(1.4f);
        int[][] st = {{android.R.attr.state_checked}, {}};
        applySwitch.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{ACC, 0xFFBDBDBD}));
        applySwitch.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{0x66FF9A1F, 0xFF555555}));
        row.addView(applySwitch);
        c1.addView(row);
        TextView what = text("Best Android resampler (stopband 194 dB) · audioserver restart · DAC analog gain forced to maximum · output impedance report · stays applied after reboots and re-plugs.\n"
                + "Keep the Android volume low before putting headphones on: the DAC is driven at full analog level.", 11, SUB, false);
        what.setPadding(0, dp(10), 0, 0);
        c1.addView(what);

        LinearLayout c2 = panel(root);
        c2.addView(text("Report", 14, ACC, true));
        log = text("Switch Apply all on to run.", 11, TXT, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setPadding(0, dp(8), 0, 0);
        c2.addView(log);

        FrameLayout frame = new FrameLayout(this);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        buildSplash(frame);

        applySwitch.setOnCheckedChangeListener((v, on) -> { if (!quiet) run(on); });
        io.execute(this::loadState);
    }

    LinearLayout panel(LinearLayout parent) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(14), dp(14), dp(14), dp(14));
        p.setBackground(round(CARD, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(p, lp);
        return p;
    }

    View buildHero() {
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(round(BG, 5));
        ImageView bg = new ImageView(this);
        bg.setImageResource(R.drawable.hires_wave);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bg.setAlpha(0.8f);
        hero.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xE60D0F12, 0x330D0F12}));
        hero.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(14), dp(16), dp(14), dp(16));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        head.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(text("VTLoutput_HQ", 26, 0xFFFFFFFF, true));
        titles.addView(text("USB-C DAC · all in one", 12, 0xFFBFE9F2, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView badge = new ImageView(this);
        badge.setImageResource(R.drawable.hires_badge);
        head.addView(badge, new LinearLayout.LayoutParams(dp(52), dp(52)));
        hero.addView(head, new FrameLayout.LayoutParams(-1, -1));
        return hero;
    }

    void buildSplash(FrameLayout frame) {
        splash = new FrameLayout(this);
        splash.setBackgroundColor(BG);
        splash.setClickable(true);
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.hires_badge);
        iv.setCameraDistance(dp(12000));
        splash.addView(iv, new FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER));
        frame.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        ObjectAnimator spin = ObjectAnimator.ofFloat(iv, "rotationY", 0f, 720f);
        ObjectAnimator sx = ObjectAnimator.ofFloat(iv, "scaleX", 0.6f, 1f);
        ObjectAnimator sy = ObjectAnimator.ofFloat(iv, "scaleY", 0.6f, 1f);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(spin, sx, sy);
        set.setDuration(1500);
        set.setInterpolator(new DecelerateInterpolator(1.4f));
        set.start();
        ui.postDelayed(() -> {
            if (splash == null) return;
            splash.animate().alpha(0f).setDuration(350).withEndAction(() -> {
                if (splash != null && splash.getParent() != null) ((ViewGroup) splash.getParent()).removeView(splash);
                splash = null;
            }).start();
        }, 1700);
    }

    // ------------------------------------------------------------------ state
    void loadState() {
        Root.Result r = Root.sh("[ -f " + Root.BASE + "/enabled ] && echo ON || echo OFF; cat " + Root.BASE + "/report.txt 2>/dev/null", 10);
        ui.post(() -> {
            if (r.code == -1) { setLog("No root access. Grant root to VTLoutput_HQ in Magisk, then reopen the app.\n" + r.out); return; }
            boolean on = r.out.startsWith("ON");
            quiet = true;
            applySwitch.setChecked(on);
            quiet = false;
            stateLine.setText(on ? "On - persistent" : "Off");
            String rep = r.out.contains("\n") ? r.out.substring(r.out.indexOf('\n') + 1).trim() : "";
            if (!rep.isEmpty()) setLog("Last report:\n" + rep);
        });
    }

    void setLog(String s) { log.setText(s); }

    void run(boolean on) {
        if (busy) return;
        busy = true;
        applySwitch.setEnabled(false);
        stateLine.setText(on ? "Applying..." : "Reverting...");
        setLog(on ? "Running - this takes up to 40 s (audioserver restarts, music pauses briefly)..." : "Reverting...");
        io.execute(() -> {
            String out;
            int code;
            try {
                String zip = new File(getCacheDir(), "module.zip").getAbsolutePath();
                try (InputStream in = getAssets().open("module.zip"); FileOutputStream o = new FileOutputStream(zip)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                }
                Root.Result r = Root.sh(script(zip, on), 120);
                out = r.out;
                code = r.code;
            } catch (Exception e) {
                out = "Failed: " + e.getMessage();
                code = -3;
            }
            final String fo = out;
            final boolean ok = code == 0 && !fo.contains("su failed");
            ui.post(() -> {
                busy = false;
                applySwitch.setEnabled(true);
                quiet = true;
                applySwitch.setChecked(ok == on);   // a failed turn-on goes back to off, a failed turn-off stays on
                quiet = false;
                stateLine.setText(ok ? (on ? "On - persistent" : "Off") : "Failed - see report");
                setLog(fo.isEmpty() ? "(no output)" : fo);
            });
        });
    }

    /** Extract the bundled module next to the config, install/update it for boot persistence, run it. */
    static String script(String zip, boolean on) {
        String rt = Root.BASE + "/runtime";
        StringBuilder s = new StringBuilder();
        s.append("mkdir -p ").append(rt).append("\n");
        s.append("cp '").append(zip).append("' /data/local/tmp/vtlo_usb_audio_hq.zip && chmod 644 /data/local/tmp/vtlo_usb_audio_hq.zip\n");
        s.append("unzip -oq /data/local/tmp/vtlo_usb_audio_hq.zip -d ").append(rt).append(" || echo 'unzip failed'\n");
        s.append("chmod -R 755 ").append(rt).append("\n");
        if (on) {
            s.append("if ! grep -q '^versionCode=").append(MODULE_CODE).append("$' ").append(Root.MOD).append("/module.prop 2>/dev/null; then\n")
                    .append("  if command -v magisk >/dev/null 2>&1; then magisk --install-module /data/local/tmp/vtlo_usb_audio_hq.zip >/dev/null 2>&1 && echo 'Module v2.0 installed/updated: reboot once so it also applies at boot.';\n")
                    .append("  elif command -v ksud >/dev/null 2>&1; then ksud module install /data/local/tmp/vtlo_usb_audio_hq.zip >/dev/null 2>&1 && echo 'Module v2.0 installed: reboot once.';\n")
                    .append("  else echo 'No Magisk/KernelSU found: applied for this session only (re-apply after reboot).'; fi\nfi\n");
        }
        s.append("sh ").append(rt).append("/all.sh ").append(on ? "manual" : "off").append(" 2>&1\n");
        s.append("rm -f /data/local/tmp/vtlo_usb_audio_hq.zip\n");
        return s.toString();
    }
}
