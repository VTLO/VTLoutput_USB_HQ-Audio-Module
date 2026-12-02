package fr.vtlo.usbaudiohq;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Auto.on(c)) {
            try { WatchService.start(c); } catch (Exception ignored) { }
        }
    }
}
