package fr.vtlo.usbaudiohq;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppTest {
    @Test
    public void launchesWithOneSwitchAndNoService() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(a.applySwitch);
        assertFalse(a.applySwitch.isChecked());
        assertNotNull(a.splash);
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS);
        assertNull(a.splash);
        // no notification, no service, no boot receiver, no runtime permission
        android.content.pm.PackageInfo pi = a.getPackageManager().getPackageInfo(a.getPackageName(),
                android.content.pm.PackageManager.GET_SERVICES | android.content.pm.PackageManager.GET_RECEIVERS | android.content.pm.PackageManager.GET_PERMISSIONS);
        assertTrue(pi.services == null || pi.services.length == 0);
        assertTrue(pi.receivers == null || pi.receivers.length == 0);
        assertTrue(pi.requestedPermissions == null || pi.requestedPermissions.length == 0);
    }

    @Test
    public void bundledModuleIsComplete() throws Exception {
        Set<String> names = new HashSet<>();
        String prop = "";
        java.io.File z = new java.io.File("src/main/assets/module.zip");
        try (ZipInputStream zi = new ZipInputStream(new java.io.FileInputStream(z))) {
            ZipEntry e;
            while ((e = zi.getNextEntry()) != null) {
                names.add(e.getName());
                if (e.getName().equals("module.prop")) prop = new String(zi.readAllBytes());
            }
        }
        for (String n : new String[]{"all.sh", "lib.sh", "watch.sh", "service.sh", "post-fs-data.sh", "customize.sh", "bin/vtlo-alsactl", "system/bin/usbaudio-status"})
            assertTrue(n, names.contains(n));
        assertTrue(prop.contains("versionCode=" + MainActivity.MODULE_CODE));
    }

    @Test
    public void scriptOnAndOff() {
        String on = MainActivity.script("/cache/m.zip", true);
        assertTrue(on.contains("all.sh manual"));
        assertTrue(on.contains("magisk --install-module"));
        String off = MainActivity.script("/cache/m.zip", false);
        assertTrue(off.contains("all.sh off"));
        assertFalse(off.contains("--install-module"));
    }
}
