package fr.vtlo.usbaudiohq;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AutoTest {
    @Test
    public void qualityTiers() {
        Quality q = Quality.parse("LIVE  format=S24_3LE  channels=2  rate=192000 Hz");
        assertTrue(q.live); assertEquals(24, q.bits); assertEquals(Quality.HIRES, q.tier());
        assertEquals("Hi-Res 24-bit / 192 kHz", q.headline());
        q = Quality.parse("LIVE format=S16_LE channels=2 rate=44100");
        assertEquals(Quality.CD, q.tier()); assertEquals("CD quality 16-bit / 44.1 kHz", q.headline());
        q = Quality.parse("LIVE format=S16_LE channels=2 rate=48000");
        assertEquals(Quality.STANDARD, q.tier());
        q = Quality.parse("LIVE format=S32_LE channels=2 rate=48000");
        assertEquals(Quality.HIRES, q.tier());
        assertEquals(0, Quality.parse("nothing").tier());
    }

    @Test
    public void plugScriptAndRestore() {
        Context c = RuntimeEnvironment.getApplication();
        SharedPreferences p = Auto.prefs(c);
        p.edit().clear().putString(Auto.K_CFG, "PROFILE=ultra\n").putInt("hw_PCM Playback Volume", 80).apply();
        String s = Auto.plugScript(p, "/t");
        assertTrue(s.contains("apply.sh"));
        assertTrue(s.contains("killall audioserver"));
        assertTrue(s.contains("PROFILE=ultra"));
        assertTrue(s.contains("[ -s " + Root.BASE + "/config ] ||"));   // never overwrite an existing config
        p.edit().putBoolean(Auto.K_RESTART, false).putBoolean(Auto.K_GAIN, false).apply();
        s = Auto.plugScript(p, "/t");
        assertFalse(s.contains("killall"));
        assertFalse(s.contains("@@CARD"));
        // gains: only saved values are restored, clamped to range; unknown controls untouched
        String listing = "@@CARD 2 DAC\n7\t2\tPCM Playback Volume\tint\t2\t0\t100\t1\t-6000\t0\t10,10\n8\t2\tMic Playback Volume\tint\t1\t0\t10\t1\t\t\t5\n@@END\n";
        String cmds = Auto.restoreCommands(p, listing, "/t");
        assertEquals("/t set 2 7 80\n", cmds);
        p.edit().putInt("hw_PCM Playback Volume", 999).apply();
        assertEquals("/t set 2 7 100\n", Auto.restoreCommands(p, listing, "/t"));
        assertEquals("ultra", Auto.profileOf(p));
    }

    @Test
    public void splashAndCards() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertNotNull(a.splash);
        assertTrue(a.autoOn.isChecked());
        a.applyStatus("LIVE  format=S24_3LE  channels=2  rate=96000 Hz");
        assertEquals("Hi-Res 24-bit / 96 kHz", a.qHead.getText().toString());
        a.autoRestart.setChecked(false);
        assertFalse(Auto.prefs(a).getBoolean(Auto.K_RESTART, true));
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS);
        assertNull(a.splash);
    }

    @Test
    public void serviceBuildsNotification() {
        WatchService s = Robolectric.buildService(WatchService.class).create().get();
        android.app.Notification n = s.build();
        assertNotNull(n);
        assertTrue((n.flags & android.app.Notification.FLAG_ONGOING_EVENT) != 0);
        assertNull(n.actions);          // no button that could re-run everything by a misclick
        assertNotNull(n.deleteIntent);  // swiped away -> service re-posts it without re-running
    }
}
