package fr.vtlo.usbaudiohq;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;

/** Shared logic for the background service: apply saved settings when a USB DAC shows up. */
final class Auto {
    static final String K_ON = "auto_on", K_RESTART = "auto_restart", K_GAIN = "auto_gain", K_RESTORE = "auto_restore",
            K_CFG = "last_cfg", K_STATE = "auto_state", K_WHEN = "auto_when";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("vtlo", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return prefs(c).getBoolean(K_ON, true); }

    static AudioDeviceInfo usbSink(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == AudioDeviceInfo.TYPE_USB_HEADSET) return d;
        }
        return null;
    }

    static String deviceName(AudioDeviceInfo d) {
        if (d == null) return "";
        CharSequence n = d.getProductName();
        return n == null ? "USB audio" : n.toString();
    }

    /** Shell script run as root on plug: restore config, apply, optionally restart audioserver, restore gains. */
    static String plugScript(SharedPreferences p, String tool) {
        StringBuilder s = new StringBuilder();
        s.append("mkdir -p ").append(Root.BASE).append("\n");
        String cfg = p.getString(K_CFG, "");
        if (p.getBoolean(K_RESTORE, true) && !cfg.isEmpty()) {
            s.append("[ -s ").append(Root.BASE).append("/config ] || cat > ").append(Root.BASE).append("/config <<'VTLO_EOF'\n")
                    .append(cfg.endsWith("\n") ? cfg : cfg + "\n").append("VTLO_EOF\n");
        }
        s.append("[ -f ").append(Root.MOD).append("/disable ] && { echo 'module disabled'; exit 0; }\n");
        s.append("sh ").append(Root.MOD).append("/apply.sh >/dev/null 2>&1; echo applied\n");
        if (p.getBoolean(K_RESTART, true)) {
            s.append("killall audioserver 2>/dev/null || pkill -x audioserver; sleep 3; echo audioserver-restarted\n");
        }
        if (p.getBoolean(K_GAIN, true)) {
            s.append("i=0; while [ $i -lt 10 ] && ! ls /proc/asound/card*/usbid >/dev/null 2>&1; do sleep 1; i=$((i+1)); done\n");
            s.append("for d in /proc/asound/card*; do [ -e \"$d/usbid\" ] || continue; n=${d##*card}; echo \"@@CARD $n $(cat $d/id)\"; ")
                    .append(tool).append(" list $n 2>&1; done\necho @@END\n");
        }
        return s.toString();
    }

    /** Parse the @@CARD listing and build "set" commands for every saved hw_ value. Never invents levels. */
    static String restoreCommands(SharedPreferences p, String listing, String tool) {
        StringBuilder s = new StringBuilder();
        for (MainActivity.GainCtl g : MainActivity.parseGain(listing)) {
            String k = "hw_" + g.name;
            if (!p.contains(k)) continue;
            int v = Math.max(g.min, Math.min(g.max, p.getInt(k, g.cur)));
            s.append(tool).append(" set ").append(g.card).append(' ').append(g.numid).append(' ').append(v).append("\n");
        }
        return s.toString();
    }

    /** Full sequence, blocking. Returns a short human summary. */
    static String onPlugged(Context c) {
        SharedPreferences p = prefs(c);
        String tool = Root.BASE + "/vtlo-alsactl";
        if (p.getBoolean(K_GAIN, true)) ensureTool(c);
        Root.Result r = Root.sh(plugScript(p, tool), 40);
        if (r.code == -1) return "No root";
        StringBuilder sum = new StringBuilder();
        if (r.out.contains("module disabled")) return "Module disabled";
        sum.append("settings applied");
        if (r.out.contains("audioserver-restarted")) sum.append(", audioserver restarted");
        if (r.out.contains("@@CARD")) {
            String cmds = restoreCommands(p, r.out, tool);
            if (!cmds.isEmpty()) {
                Root.sh(cmds, 15);
                sum.append(", DAC levels restored");
            }
        }
        return sum.toString();
    }

    /** Copy the bundled ALSA tool next to the config (needed when the app never scanned). */
    static void ensureTool(Context c) {
        try {
            java.io.File tmp = new java.io.File(c.getCacheDir(), "vtlo-alsactl");
            try (java.io.InputStream in = c.getAssets().open("vtlo-alsactl"); java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            String t = Root.BASE + "/vtlo-alsactl";
            Root.sh("mkdir -p " + Root.BASE + "; cp " + tmp.getAbsolutePath() + " " + t + " && chmod 755 " + t, 10);
        } catch (Exception ignored) { }
    }

    static String profileOf(SharedPreferences p) {
        for (String l : p.getString(K_CFG, "").split("\n")) if (l.startsWith("PROFILE=")) return l.substring(8).trim();
        return "";
    }
}
