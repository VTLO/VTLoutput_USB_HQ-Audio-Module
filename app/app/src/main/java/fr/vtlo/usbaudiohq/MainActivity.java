package fr.vtlo.usbaudiohq;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.animation.ObjectAnimator;
import android.animation.AnimatorSet;
import android.view.animation.DecelerateInterpolator;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final int BG = 0xFF1E1E1E, CARD = 0xFF2C2C2C, CARD2 = 0xFF3A3A3A, ACC = 0xFFFF9A1F,
            TXT = 0xFFDADADA, SUB = 0xFF8F8F8F, WARN = 0xFFFFC24B, BAD = 0xFFF0467F, TEAL = 0xFF1BC4CE, GREEN = 0xFF45D36A;

    static final String[] PROFILES = {"hq", "ultra", "custom", "off"};
    static final String[] PROFILE_LABELS = {"HQ", "Ultra", "Custom", "Off"};
    static final String[] PROFILE_HINTS = {
            "Stopband 179 dB, half-length 408, tbw 99. Recommended.",
            "Stopband 194 dB, half-length 520, tbw 98. Heaviest filter, more CPU.",
            "Your own values. The module ignores out-of-range values (stopband 60-220, half-length 16-800, tbw 50-150).",
            "Leave Android's default resampler untouched (applies at next reboot)."};
    static final int[][] PRESETS = {{179, 408, 99}, {194, 520, 98}};
    static final int[] ENABLE_RATES = {0, 44100, 48000, 96000};
    static final String[] ENABLE_LABELS = {"Always (0 Hz)", "44100 Hz and up", "48000 Hz and up", "96000 Hz and up"};

    final ExecutorService io = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    TextView gainStatus, impSource, impBasis;
    LinearLayout gainBox, impTable;
    final List<GainCtl> gainCtls = new ArrayList<>();
    CompoundButton lastDot;
    LinearLayout bannerCard;
    TextView bannerText, bannerBtn, modBtn;
    String bundledVer = "?", installedVer = "";
    int bundledCode = 0, installedCode = 0, bannerState = 0;
    boolean pendingReboot = false;

    boolean rootOk, installed, disabled, loading = true, autoRefresh;
    String profile = "hq";
    final int[] custom = {179, 408, 99};

    TextView moduleLine, profileHint, console, statusView;
    TextView[] chips = new TextView[4];
    Slider sbSlider, hlSlider, tbwSlider, afSlider, admSlider;
    Spinner enableSpinner;
    CompoundButton admSwitch, moduleSwitch, autoSwitch, specSwitch;
    ResponseView respView;
    PathView pathView;
    SpectrumView specView;
    Visualizer viz;
    TextView tileRate, tileFmt, tileCh, tileSrc;
    WaveView waveView;
    TextView qHead, qSub;
    TextView[] qChips = new TextView[3];
    TextView autoState;
    FrameLayout splash;

    // ---------------------------------------------------------------- UI helpers
    int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(Math.min(radiusDp, 5)));
        return g;
    }

    /** Device-style panel: title bar with power dot, returns the body. */
    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(round(CARD, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(outer, lp);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(round(0xFF363636, 5));
        bar.setPadding(dp(10), dp(8), dp(10), dp(8));
        LiveButton dot = new LiveButton(this, "", LiveButton.DOT);
        dot.setChecked(true);
        dot.setClickable(false);
        lastDot = dot;
        bar.addView(dot, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView t = text(title, 14, TXT, true);
        t.setPadding(dp(10), 0, 0, 0);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(text("...", 13, SUB, true));
        outer.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(8), dp(14), dp(14));
        outer.addView(body, new LinearLayout.LayoutParams(-1, -2));
        return body;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView mono(int sp) {
        TextView t = text("", sp, TXT, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        t.setBackground(round(0xFF181818, 5));
        t.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    TextView button(LinearLayout parent, String label, int color, Runnable action) {
        TextView b = text(label, 14, color == ACC ? 0xFF1A1100 : TXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = round(color == ACC ? ACC : CARD2, 4);
        if (color == WARN || color == BAD) bg.setStroke(dp(1), color);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null));
        if (color == WARN || color == BAD) b.setTextColor(color);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(b, lp);
        return b;
    }

    CompoundButton toggle(LinearLayout parent, String label) {
        LiveButton s = new LiveButton(this, label, LiveButton.BOX);
        boolean horiz = parent.getOrientation() == LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp = horiz ? new LinearLayout.LayoutParams(0, -2, 1f) : new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(s, lp);
        return s;
    }

    final class Slider {
        final KnobView knob;

        Slider(LinearLayout parent, String name, int min, int max, String unit, Runnable onUser) {
            knob = new KnobView(this_(), name, min, max, v -> v + unit);
            knob.listener = (v, fromUser, finished) -> { if (fromUser && onUser != null) onUser.run(); };
            boolean horiz = parent.getOrientation() == LinearLayout.HORIZONTAL;
            parent.addView(knob, horiz ? new LinearLayout.LayoutParams(0, -2, 1f) : new LinearLayout.LayoutParams(-1, -2));
        }

        int get() { return knob.get(); }
        void set(int v) { knob.set(v); }
        void enable(boolean e) { knob.setEnabled(e); }
    }

    MainActivity this_() { return this; }

    // ---------------------------------------------------------------- lifecycle
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("vtlo", MODE_PRIVATE);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(32));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        FrameLayout frame = new FrameLayout(this);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        buildSplash(frame);

        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(round(0xFF0D0F12, 5));
        ImageView heroBg = new ImageView(this);
        heroBg.setImageResource(R.drawable.hires_wave);
        heroBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroBg.setAlpha(0.8f);
        hero.addView(heroBg, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xE60D0F12, 0x330D0F12}));
        hero.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(14), dp(16), dp(14), dp(16));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        head.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(text("VTLoutput_HQ", 26, 0xFFFFFFFF, true));
        titles.addView(text("USB DAC audio control", 12, 0xFFBFE9F2, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView badge = new ImageView(this);
        badge.setImageResource(R.drawable.hires_badge);
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        head.addView(badge, new LinearLayout.LayoutParams(dp(52), dp(52)));
        hero.addView(head, new FrameLayout.LayoutParams(-1, -1));
        root.addView(hero, new LinearLayout.LayoutParams(-1, dp(104)));

        // --- Setup banner (module install / update / reboot)
        bannerCard = card(root, "Setup");
        bannerText = text("", 14, TXT, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(6);
        bannerCard.addView(bannerText, blp);
        bannerBtn = button(bannerCard, "...", ACC, this::bannerAction);
        readBundled();

        buildQualityCard(root);
        buildAutoCard(root);

        // --- Signal path card
        LinearLayout sp = card(root, "Signal path");
        pathView = new PathView(this);
        sp.addView(pathView, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        tileRate = tile(tiles, "RATE Hz");
        tileFmt = tile(tiles, "FORMAT");
        tileCh = tile(tiles, "CH");
        tileSrc = tile(tiles, "SRC");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(10);
        sp.addView(tiles, tlp);

        // --- Spectrum card
        LinearLayout sc = card(root, "Spectrum (beta)");
        specView = new SpectrumView(this);
        specView.setMessage("Spectrum off");
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(-1, -2);
        svlp.topMargin = dp(8);
        sc.addView(specView, svlp);
        specSwitch = lastDot;
        specSwitch.setClickable(true);
        specSwitch.setChecked(false);
        specSwitch.setOnCheckedChangeListener((v, on) -> { if (on) startSpectrum(); else stopSpectrum(); });
        sc.addView(text("Tap the orange dot to switch on. Uses Android's Visualizer on the output mix, which needs the microphone permission. Nothing is recorded or stored.", 11, SUB, false));

        // --- Resampler card
        LinearLayout rs = card(root, "Resampler profile");
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView c = text(PROFILE_LABELS[i], 14, TXT, true);
            c.setGravity(Gravity.CENTER);
            c.setPadding(0, dp(10), 0, dp(10));
            c.setOnClickListener(v -> selectProfile(PROFILES[idx]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.rightMargin = i < 3 ? dp(6) : 0;
            chipRow.addView(c, lp);
            chips[i] = c;
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(10);
        rs.addView(chipRow, clp);
        profileHint = text("", 12, SUB, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(8);
        rs.addView(profileHint, hlp);
        respView = new ResponseView(this);
        LinearLayout.LayoutParams rvlp = new LinearLayout.LayoutParams(-1, -2);
        rvlp.topMargin = dp(8);
        rs.addView(respView, rvlp);

        LinearLayout kr1 = new LinearLayout(this);
        kr1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams k1 = new LinearLayout.LayoutParams(-1, -2);
        k1.topMargin = dp(10);
        rs.addView(kr1, k1);
        sbSlider = new Slider(kr1, "Stopband", 60, 220, " dB", () -> storeCustom());
        hlSlider = new Slider(kr1, "Half-length", 16, 800, "", () -> storeCustom());
        tbwSlider = new Slider(kr1, "TBW", 50, 150, " %", () -> storeCustom());

        TextView er = text("Apply filter when output rate is", 13, SUB, false);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.topMargin = dp(14);
        rs.addView(er, elp);
        enableSpinner = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ENABLE_LABELS);
        enableSpinner.setAdapter(ad);
        enableSpinner.setSelection(1);
        rs.addView(enableSpinner, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout kr2 = new LinearLayout(this);
        kr2.setOrientation(LinearLayout.HORIZONTAL);
        kr2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams k2 = new LinearLayout.LayoutParams(-1, -2);
        k2.topMargin = dp(10);
        rs.addView(kr2, k2);
        afSlider = new Slider(kr2, "AF quality", 0, 7, "", null);
        afSlider.set(7);
        admSlider = new Slider(kr2, "Buffer", 0, 20, " ms", null);
        admSwitch = toggle(kr2, "Buffer override");
        admSlider.set(2);
        admSwitch.setOnCheckedChangeListener((v, on) -> admSlider.enable(on));
        admSlider.enable(false);
        rs.addView(text("AF quality (0-7, 7 = best) is read only when audioserver starts: use \"Restart audio server\" or reboot. Lower Tensor buffering can cut jitter but may cause dropouts: leave the override off unless you hear problems.", 11, SUB, false));

        buildGainCard(root);
        buildImpedanceCard(root);

        // --- Actions card
        LinearLayout ac = card(root, "Actions");
        button(ac, "Save & apply now", ACC, () -> saveAndApply(true));
        button(ac, "Save only (applies at next boot)", CARD2, () -> saveAndApply(false));
        button(ac, "Restart audio server", WARN, () -> confirm(
                "Restart audioserver? All audio stops for a moment; apps may need to restart playback.", this::restartAudio));
        button(ac, "Reboot", BAD, () -> confirm("Reboot the phone now?", this::reboot));
        console = mono(12);
        console.setText("Ready.");
        ac.addView(console);
        ac.addView(text("After \"Save & apply now\", pause and restart the track in Deezer to hear the change.", 11, SUB, false));

        // --- Module card
        LinearLayout mod = card(root, "Module");
        moduleLine = text("Checking root...", 14, TXT, true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = dp(6);
        mod.addView(moduleLine, mlp);
        moduleSwitch = lastDot;
        moduleSwitch.setClickable(true);
        moduleSwitch.setOnCheckedChangeListener((v, on) -> { if (!loading) setModuleEnabled(on); });
        modBtn = button(mod, "Install / reinstall module", CARD2, this::installModule);
        button(mod, "Save module zip to Downloads (manual flash)", CARD2, this::saveModuleZip);

        // --- Status card
        LinearLayout st = card(root, "Live USB status");
        autoSwitch = toggle(st, "Auto-refresh (2 s)");
        autoSwitch.setOnCheckedChangeListener((v, on) -> {
            autoRefresh = on;
            if (on) tick();
        });
        button(st, "Refresh now", CARD2, this::refreshStatus);
        statusView = mono(11);
        statusView.setText("Play music, then refresh.");
        st.addView(statusView);
        autoSwitch.setChecked(true);

        // --- Log card
        LinearLayout lg = card(root, "Module log");
        button(lg, "Show log", CARD2, () -> runToConsole("tail -n 40 " + Root.BASE + "/log.txt 2>&1 || echo 'no log yet'"));
        button(lg, "Clear log", CARD2, () -> runToConsole(": > " + Root.BASE + "/log.txt && echo cleared"));

        selectProfile("hq");
        detect();
        updateImpedance("");
    }

    @Override protected void onResume() {
        super.onResume();
        if (autoRefresh) tick();
        if (specSwitch != null && specSwitch.isChecked()) startSpectrum();
    }
    @Override protected void onDestroy() { super.onDestroy(); stopViz(); io.shutdownNow(); }

    // ---------------------------------------------------------------- profile logic
    void storeCustom() {
        if (!"custom".equals(profile)) return;
        custom[0] = sbSlider.get();
        custom[1] = hlSlider.get();
        custom[2] = tbwSlider.get();
        updateResponse();
    }

    void updateResponse() {
        if (respView == null) return;
        respView.setParams(sbSlider.get(), hlSlider.get(), tbwSlider.get(), !"off".equals(profile));
    }

    void selectProfile(String p) {
        profile = p;
        int idx = 0;
        for (int i = 0; i < PROFILES.length; i++) if (PROFILES[i].equals(p)) idx = i;
        for (int i = 0; i < 4; i++) {
            boolean sel = i == idx;
            chips[i].setBackground(round(sel ? ACC : CARD2, 10));
            chips[i].setTextColor(sel ? 0xFF1A1100 : TXT);
        }
        profileHint.setText(PROFILE_HINTS[idx]);
        boolean isCustom = "custom".equals(p);
        int[] vals = isCustom ? custom : (idx < 2 ? PRESETS[idx] : custom);
        sbSlider.set(vals[0]);
        hlSlider.set(vals[1]);
        tbwSlider.set(vals[2]);
        sbSlider.enable(isCustom);
        hlSlider.enable(isCustom);
        tbwSlider.enable(isCustom);
        enableSpinner.setEnabled(!"off".equals(p));
        afSlider.enable(!"off".equals(p));
        updateResponse();
    }

    String configText() {
        int er = ENABLE_RATES[enableSpinner.getSelectedItemPosition()];
        return "# USB Audio HQ config (written by the app)\n"
                + "PROFILE=" + profile + "\n"
                + "CUSTOM_SB=" + custom[0] + "\n"
                + "CUSTOM_HL=" + custom[1] + "\n"
                + "CUSTOM_TBW=" + custom[2] + "\n"
                + "ENABLE_AT=" + er + "\n"
                + "AF_QUALITY=" + afSlider.get() + "\n"
                + "ADM_BUFFERING_MS=" + (admSwitch.isChecked() ? String.valueOf(admSlider.get()) : "") + "\n";
    }

    void loadConfig(String text) {
        int[] c = custom.clone();
        String prof = "hq";
        int enableAt = 44100, afq = 7, adm = -1;
        for (String raw : text.split("\n")) {
            String line = raw;
            int h = line.indexOf('#');
            if (h >= 0) line = line.substring(0, h);
            line = line.trim();
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
            try {
                switch (k) {
                    case "PROFILE": prof = v; break;
                    case "CUSTOM_SB": c[0] = Integer.parseInt(v); break;
                    case "CUSTOM_HL": c[1] = Integer.parseInt(v); break;
                    case "CUSTOM_TBW": c[2] = Integer.parseInt(v); break;
                    case "ENABLE_AT": enableAt = Integer.parseInt(v); break;
                    case "AF_QUALITY": afq = Integer.parseInt(v); break;
                    case "ADM_BUFFERING_MS": adm = v.isEmpty() ? -1 : Integer.parseInt(v); break;
                    default: break;
                }
            } catch (NumberFormatException ignored) { }
        }
        System.arraycopy(c, 0, custom, 0, 3);
        int sel = 1;
        for (int i = 0; i < ENABLE_RATES.length; i++) if (ENABLE_RATES[i] == enableAt) sel = i;
        enableSpinner.setSelection(sel);
        afSlider.set(afq);
        admSwitch.setChecked(adm >= 0);
        if (adm >= 0) admSlider.set(adm);
        boolean known = false;
        for (String p : PROFILES) if (p.equals(prof)) known = true;
        selectProfile(known ? prof : "hq");
    }

    // ---------------------------------------------------------------- root actions
    void bg(Runnable r) { try { io.execute(r); } catch (Exception ignored) { } }
    void onUi(Runnable r) { ui.post(r); }

    void detect() {
        bg(() -> {
            String script = "echo uid=$(id -u)\n"
                    + "[ -f " + Root.MOD + "/module.prop ] && echo installed=1\n"
                    + "[ -f " + Root.MOD + "/disable ] && echo disabled=1\n"
                    + "[ -f " + Root.MOD + "/remove ] && echo removing=1\n"
                    + "grep -E '^version(Code)?=' " + Root.MOD + "/module.prop 2>/dev/null\n"
                    + "echo ---CFG---\n"
                    + "cat " + Root.BASE + "/config 2>/dev/null";
            Root.Result r = Root.sh(script, 20);
            onUi(() -> {
                String[] parts = r.out.split("---CFG---", 2);
                String head = parts[0];
                rootOk = head.contains("uid=0");
                installed = head.contains("installed=1");
                disabled = head.contains("disabled=1");
                String ver = "";
                installedCode = 0;
                for (String l : head.split("\n")) {
                    if (l.startsWith("version=")) ver = l.substring(8).trim();
                    if (l.startsWith("versionCode=")) {
                        try { installedCode = Integer.parseInt(l.substring(12).trim()); } catch (NumberFormatException ignored) { }
                    }
                }
                installedVer = ver;
                loading = true;
                if (!rootOk) {
                    moduleLine.setText("Root access denied");
                    moduleLine.setTextColor(BAD);
                } else if (!installed) {
                    moduleLine.setText("Module not installed");
                    moduleLine.setTextColor(WARN);
                } else {
                    moduleLine.setText("Module " + ver + (disabled ? " - disabled (reboot to apply)" : " - active"));
                    moduleLine.setTextColor(disabled ? WARN : ACC);
                }
                moduleSwitch.setChecked(installed && !disabled);
                moduleSwitch.setEnabled(installed);
                if (parts.length > 1 && !parts[1].trim().isEmpty()) loadConfig(parts[1]);
                else if (rootOk && installed && prefs.getBoolean(Auto.K_RESTORE, true) && !prefs.getString(Auto.K_CFG, "").isEmpty()) {
                    loadConfig(prefs.getString(Auto.K_CFG, ""));
                    final String cfg = prefs.getString(Auto.K_CFG, "");
                    bg(() -> Root.sh("mkdir -p " + Root.BASE + "\ncat > " + Root.BASE + "/config <<'VTLO_EOF'\n" + cfg + "VTLO_EOF\nsh " + Root.MOD + "/apply.sh >/dev/null 2>&1", 20));
                }
                if (rootOk && installed) onRootReady();
                loading = false;
                updateBanner();
                if (rootOk && installed) tick();
            });
        });
    }

    // ---------------------------------------------------------------- splash / quality / auto
    void buildSplash(FrameLayout frame) {
        splash = new FrameLayout(this);
        splash.setBackgroundColor(0xFF0D0F12);
        splash.setClickable(true);
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.hires_badge);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER);
        splash.addView(iv, lp);
        frame.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        iv.setCameraDistance(dp(12000));
        ObjectAnimator spin = ObjectAnimator.ofFloat(iv, "rotationY", 0f, 720f);
        spin.setDuration(1500);
        spin.setInterpolator(new DecelerateInterpolator(1.4f));
        ObjectAnimator sx = ObjectAnimator.ofFloat(iv, "scaleX", 0.6f, 1f);
        ObjectAnimator sy = ObjectAnimator.ofFloat(iv, "scaleY", 0.6f, 1f);
        sx.setDuration(1500);
        sy.setDuration(1500);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(spin, sx, sy);
        set.start();
        ui.postDelayed(() -> {
            if (splash == null) return;
            splash.animate().alpha(0f).setDuration(350).withEndAction(() -> {
                ((ViewGroup) splash.getParent()).removeView(splash);
                splash = null;
            }).start();
        }, 1700);
    }

    void buildQualityCard(LinearLayout root) {
        LinearLayout qc = card(root, "Quality");
        qHead = text("Idle - play something", 18, ACC, true);
        qc.addView(qHead);
        qSub = text("Format of the stream Android sends to the DAC", 11, SUB, false);
        qc.addView(qSub);
        waveView = new WaveView(this);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, dp(70));
        wlp.topMargin = dp(8);
        qc.addView(waveView, wlp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(8);
        qc.addView(row, rlp);
        String[] names = {"Standard\n16-bit / 48k", "CD\n16-bit / 44.1k", "Hi-Res\n24-bit up to 192k"};
        for (int i = 0; i < 3; i++) {
            TextView t = text(names[i], 11, SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(10), dp(4), dp(10));
            t.setBackground(round(0xFF181818, 4));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
            clp.leftMargin = i == 0 ? 0 : dp(6);
            row.addView(t, clp);
            qChips[i] = t;
        }
    }

    void updateQuality(Quality q) {
        if (qHead == null) return;
        qHead.setText(q.headline());
        qHead.setTextColor(q.tier() == Quality.HIRES ? ACC : q.live ? TXT : SUB);
        waveView.setRate(q.rate);
        for (int i = 0; i < 3; i++) {
            boolean on = q.tier() == i + 1;
            qChips[i].setBackground(round(on ? ACC : 0xFF181818, 4));
            qChips[i].setTextColor(on ? 0xFF1A1100 : SUB);
        }
    }

    CompoundButton autoOn, autoRestart, autoGain, autoRestore;

    void buildAutoCard(LinearLayout root) {
        LinearLayout ac = card(root, "Auto mode");
        ac.addView(text("A background service watches for a USB DAC / headphones. When one is plugged in it re-applies your saved resampler settings, restarts audioserver and restores your saved DAC levels. It cannot see whether headphones are attached to the dongle: a USB audio output appearing is the trigger.", 11, SUB, false));
        autoOn = toggle(ac, "Run in background (notification, starts at boot)");
        autoRestart = toggle(ac, "Restart audioserver on plug");
        autoGain = toggle(ac, "Restore DAC analog levels on plug");
        autoRestore = toggle(ac, "Restore last used settings");
        autoOn.setChecked(prefs.getBoolean(Auto.K_ON, true));
        autoRestart.setChecked(prefs.getBoolean(Auto.K_RESTART, true));
        autoGain.setChecked(prefs.getBoolean(Auto.K_GAIN, true));
        autoRestore.setChecked(prefs.getBoolean(Auto.K_RESTORE, true));
        autoOn.setOnCheckedChangeListener((v, on) -> { prefs.edit().putBoolean(Auto.K_ON, on).apply(); applyAutoService(); });
        autoRestart.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(Auto.K_RESTART, on).apply());
        autoGain.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(Auto.K_GAIN, on).apply());
        autoRestore.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(Auto.K_RESTORE, on).apply());
        autoState = mono(11);
        autoState.setText(prefs.getString(Auto.K_STATE, "No automatic run yet."));
        ac.addView(autoState);
        button(ac, "Apply now (apply + restart audioserver + restore levels)", ACC, () -> {
            if (!rootOk) { toast("Root access needed"); return; }
            autoState.setText("Running...");
            bg(() -> {
                String sum = Auto.onPlugged(this);
                onUi(() -> { autoState.setText(sum); scanGain(); });
            });
        });
        button(ac, "Force audioserver restart", CARD2, this::restartAudio);
    }

    void applyAutoService() {
        if (prefs.getBoolean(Auto.K_ON, true)) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77);
            }
            try { WatchService.start(this); } catch (Exception e) { toast("Service: " + e.getMessage()); }
            if (rootOk) bg(() -> Root.sh("mkdir -p " + Root.BASE + "; echo 1 > " + Root.BASE + "/auto_on", 5));
        } else {
            WatchService.stop(this);
            if (rootOk) bg(() -> Root.sh("echo 0 > " + Root.BASE + "/auto_on", 5));
        }
    }

    boolean rootReadyDone;
    /** Root + module confirmed: start the watcher, refresh the saved DAC levels view. */
    void onRootReady() {
        if (rootReadyDone) return;
        rootReadyDone = true;
        if (prefs.getBoolean(Auto.K_ON, true)) applyAutoService();
        if (gainStatus != null && Auto.usbSink(this) != null) scanGain();
    }

    void runToConsole(String script) {
        console.setText("...");
        bg(() -> {
            Root.Result r = Root.sh(script, 30);
            onUi(() -> console.setText(r.out.isEmpty() ? "(no output, exit " + r.code + ")" : r.out));
        });
    }

    void saveAndApply(boolean live) {
        if (enableSpinner != null) prefs.edit().putString(Auto.K_CFG, configText()).apply();
        if (!rootOk) { toast("Root access needed"); return; }
        if (!installed) { toast("Install the module first"); return; }
        String script = "mkdir -p " + Root.BASE + "\n"
                + "cat > " + Root.BASE + "/config <<'VTLO_EOF'\n" + configText() + "VTLO_EOF\n"
                + "echo 'config saved'\n"
                + (live ? "sh " + Root.MOD + "/apply.sh\ntail -n 12 " + Root.BASE + "/log.txt\n" : "");
        runToConsole(script);
        if (live && "off".equals(profile)) toast("Off takes effect at next reboot");
    }

    void setModuleEnabled(boolean on) {
        if (!rootOk || !installed) return;
        runToConsole((on ? "rm -f " : "touch ") + Root.MOD + "/disable && echo 'module "
                + (on ? "enabled" : "disabled") + " - reboot to apply'");
        moduleLine.setText(on ? "Enabled (reboot to apply)" : "Disabled (reboot to apply)");
        moduleLine.setTextColor(WARN);
    }

    void installModule() {
        if (!rootOk) { toast("Root access needed"); return; }
        console.setText("Installing...");
        bg(() -> {
            String msg;
            final boolean[] ok = {false};
            try {
                File z = new File(getCacheDir(), "module.zip");
                try (InputStream in = getAssets().open("module.zip"); OutputStream out = new FileOutputStream(z)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                String t = "/data/local/tmp/vtlo_usb_audio_hq.zip";
                Root.Result r = Root.sh("cp '" + z.getAbsolutePath() + "' " + t + " && chmod 644 " + t + "\n"
                        + "if command -v magisk >/dev/null 2>&1; then magisk --install-module " + t + "\n"
                        + "elif command -v ksud >/dev/null 2>&1; then ksud module install " + t + "\n"
                        + "elif command -v apd >/dev/null 2>&1; then apd module install " + t + "\n"
                        + "else echo 'No Magisk / KernelSU / APatch binary found'; fi\n"
                        + "rm -f " + t, 120);
                ok[0] = r.code == 0 && !r.out.contains("No Magisk");
                msg = r.out + (ok[0] ? "\n\nModule installed - reboot to activate." : "\n\nInstall did not complete.");
            } catch (Exception e) {
                msg = "Install failed: " + e.getMessage();
            }
            final String m = msg;
            onUi(() -> { console.setText(m); pendingReboot = ok[0]; detect(); });
        });
    }

    void readBundled() {
        try (ZipInputStream z = new ZipInputStream(getAssets().open("module.zip"))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (!e.getName().equals("module.prop")) continue;
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = z.read(buf)) > 0) bo.write(buf, 0, n);
                for (String l : bo.toString("UTF-8").split("\n")) {
                    if (l.startsWith("version=")) bundledVer = l.substring(8).trim();
                    if (l.startsWith("versionCode=")) bundledCode = Integer.parseInt(l.substring(12).trim());
                }
            }
        } catch (Exception ignored) { }
    }

    /** bannerState: 0 hidden, 1 retry root, 2 install, 3 update, 4 reboot, 5 enable */
    void updateBanner() {
        if (pendingReboot) {
            bannerState = 4;
            bannerText.setText("Module " + bundledVer + " installed. Reboot to activate it.");
            bannerBtn.setText("Reboot now");
        } else if (!rootOk) {
            bannerState = 1;
            bannerText.setText("Root access denied. Grant root to this app in Magisk, then retry.");
            bannerBtn.setText("Retry");
        } else if (!installed) {
            bannerState = 2;
            bannerText.setText("The Magisk module is not installed. This app includes module " + bundledVer + ".");
            bannerBtn.setText("Install module " + bundledVer);
        } else if (installedCode < bundledCode) {
            bannerState = 3;
            bannerText.setText("Module update available: " + (installedVer.isEmpty() ? "old" : installedVer) + " -> " + bundledVer);
            bannerBtn.setText("Update module to " + bundledVer);
        } else if (disabled) {
            bannerState = 5;
            bannerText.setText("The module is disabled.");
            bannerBtn.setText("Enable module");
        } else {
            bannerState = 0;
        }
        bannerCard.setVisibility(bannerState == 0 ? View.GONE : View.VISIBLE);
        if (modBtn != null) modBtn.setText("Install / reinstall module (" + bundledVer + ")");
    }

    void bannerAction() {
        switch (bannerState) {
            case 1: detect(); break;
            case 2: case 3: installModule(); break;
            case 4: confirm("Reboot the phone now?", this::reboot); break;
            case 5: setModuleEnabled(true); break;
            default: break;
        }
    }

    void saveModuleZip() {
        String fname = "vtlo_usb_audio_hq_" + bundledVer + ".zip";
        try (InputStream in = getAssets().open("module.zip")) {
            OutputStream o;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fname);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, "Download/");
                o = getContentResolver().openOutputStream(getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv));
            } else {
                o = new FileOutputStream(new File(getExternalFilesDir(null), fname));
            }
            try (OutputStream out = o) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            toast("Saved: " + fname);
        } catch (Exception e) {
            toast("Save failed: " + e.getMessage());
        }
    }

    void restartAudio() {
        runToConsole("killall audioserver 2>/dev/null || pkill -x audioserver; sleep 2; pidof audioserver && echo 'audioserver restarted'");
    }

    void reboot() {
        bg(() -> Root.sh("svc power reboot || reboot", 10));
    }

    void refreshStatus() {
        if (statusView == null || pathView == null) return;
        if (!rootOk || !installed) {
            statusView.setText("Module not installed / no root.");
            pathView.set(false, 0, "", 0, "");
            return;
        }
        bg(() -> {
            Root.Result r = Root.sh("sh " + Root.MOD + "/system/bin/usbaudio-status; echo; echo '== cards =='; cat /proc/asound/cards 2>&1", 15);
            onUi(() -> { statusView.setText(r.out); applyStatus(r.out); updateImpedance(r.out); });
        });
    }

    final Runnable tickRunnable = this::tick;

    void tick() {
        ui.removeCallbacks(tickRunnable);
        if (!autoRefresh) return;
        refreshStatus();
        ui.postDelayed(tickRunnable, 2000);
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tickRunnable);
        stopViz();
    }

    // ---------------------------------------------------------------- USB card hardware gain
    static final class GainCtl {
        int card, numid, min, max, count, cur;
        String cardId, name, type;
        long dbMin, dbMax;
        boolean hasDb;
        String dbText(int v) {
            if (!hasDb || max == min) return String.valueOf(v);
            return String.format(java.util.Locale.US, "%.1f dB", (dbMin + (double) (v - min) / (max - min) * (dbMax - dbMin)) / 100.0);
        }
    }

    static List<GainCtl> parseGain(String out) {
        List<GainCtl> list = new ArrayList<>();
        int card = -1;
        String cardId = "";
        for (String line : out.split("\n")) {
            if (line.startsWith("@@CARD ")) {
                String[] a = line.split(" ", 3);
                try { card = Integer.parseInt(a[1]); } catch (Exception e) { card = -1; }
                cardId = a.length > 2 ? a[2].trim() : "";
                continue;
            }
            String[] f = line.split("\t", -1);
            if (card < 0 || f.length < 11) continue;
            try {
                if (!f[1].equals("2")) continue; // mixer controls only
                String type = f[3];
                if (!type.equals("int") && !type.equals("bool")) continue;
                String nm = f[2];
                String low = nm.toLowerCase(java.util.Locale.US);
                if (low.contains("capture") || !(low.contains("volume") || low.contains("gain") || low.contains("mute") || low.contains("switch") || low.contains("level"))) continue;
                GainCtl g = new GainCtl();
                g.card = card; g.cardId = cardId; g.numid = Integer.parseInt(f[0]); g.name = nm; g.type = type;
                g.count = Integer.parseInt(f[4]); g.min = Integer.parseInt(f[5]); g.max = Integer.parseInt(f[6]);
                if (!f[8].isEmpty() && !f[9].isEmpty()) { g.hasDb = true; g.dbMin = Long.parseLong(f[8]); g.dbMax = Long.parseLong(f[9]); }
                g.cur = f[10].isEmpty() ? g.min : Integer.parseInt(f[10].split(",")[0].trim());
                list.add(g);
            } catch (NumberFormatException ignored) { }
        }
        return list;
    }

    String toolPath() { return Root.BASE + "/vtlo-alsactl"; }

    void buildGainCard(LinearLayout root) {
        LinearLayout gc = card(root, "USB card hardware gain");
        gc.addView(text("Controls the DAC's own volume/gain registers (ALSA mixer, root). Keep Android's volume high and trim here: the attenuation then happens in the DAC instead of throwing away digital bits. Only DACs that expose a USB volume control show up; many do not. Values reset when the DAC is unplugged.", 11, SUB, false));
        button(gc, "Scan USB audio card", ACC, this::scanGain);
        gainStatus = mono(11);
        gainStatus.setText("Plug in the DAC, then scan.");
        gc.addView(gainStatus);
        gainBox = new LinearLayout(this);
        gainBox.setOrientation(LinearLayout.VERTICAL);
        gc.addView(gainBox);
        button(gc, "Set all volumes to maximum", CARD2, () -> {
            for (GainCtl g : gainCtls) if (g.type.equals("int") && g.name.toLowerCase(java.util.Locale.US).contains("volume")) setGain(g, g.max);
        });
        button(gc, "Restore last used levels", CARD2, () -> {
            for (GainCtl g : gainCtls) if (prefs.contains("hw_" + g.name)) setGain(g, prefs.getInt("hw_" + g.name, g.cur));
        });
    }

    void scanGain() {
        if (!rootOk) { gainStatus.setText("Root not available."); return; }
        gainStatus.setText("Scanning...");
        io.execute(() -> {
            try {
                java.io.File tmp = new java.io.File(getCacheDir(), "vtlo-alsactl");
                try (java.io.InputStream in = getAssets().open("vtlo-alsactl"); java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                }
                String script = "mkdir -p " + Root.BASE + "; cp " + tmp.getAbsolutePath() + " " + toolPath() + " && chmod 755 " + toolPath() + "\n"
                        + "for d in /proc/asound/card*; do [ -e \"$d/usbid\" ] || continue; n=${d##*card}; echo \"@@CARD $n $(cat $d/id)\"; " + toolPath() + " list $n 2>&1; done\n"
                        + "echo @@END";
                Root.Result r = Root.sh(script.replace("\\n", "\n"), 20);
                List<GainCtl> list = parseGain(r.out);
                onUi(() -> renderGain(list, r.out));
            } catch (Exception e) {
                onUi(() -> gainStatus.setText("Scan failed: " + e.getMessage()));
            }
        });
    }

    void renderGain(List<GainCtl> list, String raw) {
        gainCtls.clear();
        gainCtls.addAll(list);
        gainBox.removeAllViews();
        if (!raw.contains("@@CARD")) { gainStatus.setText("No USB audio card detected (is the DAC plugged in?)"); return; }
        if (list.isEmpty()) { gainStatus.setText("USB card found but it exposes no playback volume/gain control to Android (typical for DACs with fixed output or buttons only).\n" + raw.replaceAll("(?m)^\\d+\\t.*$", "").trim()); return; }
        gainStatus.setText(list.size() + " control(s) on " + list.get(0).cardId);
        LinearLayout krow = null;
        int inRow = 0;
        for (GainCtl g : list) {
            if (g.type.equals("bool")) {
                CompoundButton sw = toggle(gainBox, g.name);
                sw.setChecked(g.cur != 0);
                sw.setOnCheckedChangeListener((v, on) -> setGain(g, on ? 1 : 0));
                continue;
            }
            if (krow == null || inRow == 3) {
                krow = new LinearLayout(this);
                krow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.topMargin = dp(10);
                gainBox.addView(krow, rlp);
                inRow = 0;
            }
            String shortName = g.name.replace(" Playback", "").replace(" Volume", " Vol");
            KnobView kv = new KnobView(this, shortName, g.min, g.max, g::dbText);
            kv.color = g.hasDb ? TEAL : 0xFFF5A135;
            kv.set(g.cur);
            kv.listener = (val, fromUser, finished) -> { if (finished) setGain(g, val); };
            krow.addView(kv, new LinearLayout.LayoutParams(0, -2, 1f));
            inRow++;
            if (inRow < 3 && g == list.get(list.size() - 1)) for (int q = inRow; q < 3; q++) krow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    void setGain(GainCtl g, int v) {
        g.cur = v;
        prefs.edit().putInt("hw_" + g.name, v).apply();
        io.execute(() -> {
            Root.Result r = Root.sh(toolPath() + " set " + g.card + " " + g.numid + " " + v, 10);
            onUi(() -> {
                if (r.code != 0) gainStatus.setText("Set failed: " + r.out);
                else gainStatus.setText(g.name + " = " + r.out.trim());
            });
        });
    }

    // ---------------------------------------------------------------- Output impedance (automatic, read-only)
    void buildImpedanceCard(LinearLayout root) {
        LinearLayout ic = card(root, "Output impedance");
        impSource = text("No USB DAC detected", 14, TXT, true);
        ic.addView(impSource);
        impBasis = text("", 11, SUB, false);
        ic.addView(impBasis);
        impTable = new LinearLayout(this);
        impTable.setOrientation(LinearLayout.VERTICAL);
        impTable.setBackground(round(0xFF181818, 5));
        impTable.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(10);
        ic.addView(impTable, tlp);
        ic.addView(text("Detected automatically from the USB DAC (refreshes with the live status). Android cannot read a DAC's output impedance, so it comes from a small built-in list of measured dongles or a typical 1 ohm assumption. Rule of thumb: damping factor (load / source) of 8 or more is transparent; multi-driver IEMs are the most sensitive.", 11, SUB, false));
        updateImpedance("");
    }

    void updateImpedance(String statusOut) {
        if (impTable == null) return;
        Impedance.Source src = Impedance.detect(statusOut);
        impSource.setText(src.label + "   Zo " + String.format(java.util.Locale.US, "%.1f ohm", src.zo));
        impBasis.setText(src.basis);
        impTable.removeAllViews();
        impTable.addView(impRow("Load", "Loss", "Damping", -1, true));
        int[] cols = {GREEN, WARN, BAD};
        for (Impedance.Row r : Impedance.table(src.zo)) {
            impTable.addView(impRow(r.label, String.format(java.util.Locale.US, "%.2f dB", r.lossDb),
                    r.damping > 999 ? ">999" : String.format(java.util.Locale.US, "%.0f", r.damping), cols[r.level], false));
        }
    }

    View impRow(String a, String b, String c, int dot, boolean head) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        int col = head ? SUB : TXT;
        if (head) row.addView(new View(this), new LinearLayout.LayoutParams(dp(18), 1));
        else {
            LiveButton d = new LiveButton(this, "", LiveButton.DOT);
            d.setClickable(false);
            ((GradientDrawable) d.getBackground()).setColor(dot);
            row.addView(d, new LinearLayout.LayoutParams(dp(10), dp(10)));
            row.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        }
        TextView x = text(a, 12, col, head);
        row.addView(x, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView y = text(b, 12, head ? SUB : TEAL, head);
        y.setGravity(Gravity.END);
        row.addView(y, new LinearLayout.LayoutParams(dp(70), -2));
        TextView z = text(c, 12, head ? SUB : TEAL, head);
        z.setGravity(Gravity.END);
        row.addView(z, new LinearLayout.LayoutParams(dp(64), -2));
        return row;
    }

    // ---------------------------------------------------------------- visuals
    TextView tile(LinearLayout parent, String label) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(round(0xFF181818, 5));
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        t.addView(text(label, 10, SUB, false));
        TextView v = text("-", 13, TEAL, true);
        v.setSingleLine(true);
        v.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.rightMargin = dp(6);
        parent.addView(t, lp);
        return v;
    }

    static final Pattern LIVE = Pattern.compile("LIVE\\s+format=(\\S+)\\s+channels=(\\d+)\\s+rate=(\\d+)");

    void applyStatus(String out) {
        updateQuality(Quality.parse(out));
        Matcher m = LIVE.matcher(out);
        int idx = 0;
        for (int i = 0; i < PROFILES.length; i++) if (PROFILES[i].equals(profile)) idx = i;
        String plabel = "off".equals(profile) ? "" : PROFILE_LABELS[idx] + " " + sbSlider.get() + "dB";
        if (m.find()) {
            String fmt = m.group(1);
            int ch = Integer.parseInt(m.group(2)), rate = Integer.parseInt(m.group(3));
            pathView.set(true, rate, fmt, ch, plabel);
            tileRate.setText(String.valueOf(rate));
            tileFmt.setText(fmt);
            tileCh.setText(String.valueOf(ch));
            tileSrc.setText(rate == 44100 ? "BYPASS" : "ON");
            tileSrc.setTextColor(rate == 44100 ? GREEN : WARN);
        } else {
            pathView.set(false, 0, "", 0, plabel);
            tileRate.setText("-");
            tileFmt.setText("-");
            tileCh.setText("-");
            tileSrc.setText("-");
            tileSrc.setTextColor(TEAL);
        }
    }

    void stopViz() {
        if (viz != null) {
            try { viz.setEnabled(false); viz.release(); } catch (Throwable ignored) { }
            viz = null;
        }
    }

    void startSpectrum() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
            return;
        }
        stopViz();
        try {
            viz = new Visualizer(0);
            viz.setEnabled(false);
            viz.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            final int size = viz.getCaptureSize();
            viz.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                float peak = -90f;
                @Override public void onWaveFormDataCapture(Visualizer v, byte[] wf, int sr) {
                    int pk = 0;
                    for (byte b : wf) { int a = Math.abs((b & 0xFF) - 128); if (a > pk) pk = a; }
                    peak = pk == 0 ? -90f : (float) (20 * Math.log10(pk / 128.0));
                }
                @Override public void onFftDataCapture(Visualizer v, byte[] fft, int sr) {
                    specView.push(bands(fft, sr, size), peak);
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, true);
            viz.setEnabled(true);
            specView.setMessage("Play something...");
        } catch (Throwable t) {
            stopViz();
            specSwitch.setChecked(false);
            specView.setMessage("Spectrum unavailable (" + t.getClass().getSimpleName() + ")");
        }
    }

    void stopSpectrum() {
        stopViz();
        specView.setMessage("Spectrum off");
    }

    float[] bands(byte[] fft, int srMilli, int size) {
        float[] out = new float[SpectrumView.BANDS];
        float fs = srMilli / 1000f;
        if (fs <= 0) fs = 48000f;
        int nb = fft.length / 2;
        double fMin = 30, fMax = Math.min(20000, fs / 2 * 0.98);
        for (int b = 0; b < out.length; b++) {
            double lo = fMin * Math.pow(fMax / fMin, b / (double) out.length);
            double hi = fMin * Math.pow(fMax / fMin, (b + 1) / (double) out.length);
            int k0 = Math.max(1, (int) Math.floor(lo * size / fs));
            int k1 = Math.max(k0, (int) Math.ceil(hi * size / fs));
            k1 = Math.min(k1, nb - 1);
            double mx = 0;
            for (int k = k0; k <= k1; k++) {
                double re = fft[2 * k], im = fft[2 * k + 1];
                mx = Math.max(mx, Math.hypot(re, im));
            }
            double db = 20 * Math.log10(Math.max(mx, 0.5) / 128.0);
            out[b] = (float) Math.max(0, Math.min(1, (db + 60) / 60));
        }
        return out;
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        super.onRequestPermissionsResult(rc, perms, res);
        if (rc == 77 && prefs.getBoolean(Auto.K_ON, true)) {
            try { WatchService.start(this); } catch (Exception ignored) { }
        }
        if (rc == 7) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startSpectrum();
            else { specSwitch.setChecked(false); specView.setMessage("Permission denied"); }
        }
    }

    // ---------------------------------------------------------------- misc
    void confirm(String msg, Runnable ok) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage(msg)
                .setPositiveButton("Yes", (d, w) -> ok.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
