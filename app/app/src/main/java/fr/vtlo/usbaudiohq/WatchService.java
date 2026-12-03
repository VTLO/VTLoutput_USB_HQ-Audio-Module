package fr.vtlo.usbaudiohq;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.RemoteViews;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground service: waits for a USB DAC, applies the saved settings, restarts audioserver, restores DAC levels. */
public class WatchService extends Service {
    static final String CH = "vtlo_watch", ACT_RUN = "fr.vtlo.usbaudiohq.RUN", ACT_STOP = "fr.vtlo.usbaudiohq.STOP", ACT_REPOST = "fr.vtlo.usbaudiohq.REPOST";
    static final int ID = 7;
    static final long DEBOUNCE_MS = 2000, COOLDOWN_MS = 60000, POLL_MS = 4000;

    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    AudioManager am;
    NotificationManager nm;
    boolean running;
    long lastRun;
    String lastAction = "Waiting for a USB DAC";
    String dacName = "";
    Quality quality = new Quality();
    String lastKey = "";

    final AudioDeviceCallback cb = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            for (AudioDeviceInfo d : added) if (isUsbSink(d)) { onDacChanged(); return; }
        }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
            for (AudioDeviceInfo d : removed) if (isUsbSink(d)) { onDacChanged(); return; }
        }
    };

    static boolean isUsbSink(AudioDeviceInfo d) {
        return d.isSink() && (d.getType() == AudioDeviceInfo.TYPE_USB_DEVICE || d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET);
    }

    static void start(Context c) {
        Intent i = new Intent(c, WatchService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void stop(Context c) { c.stopService(new Intent(c, WatchService.class)); }

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "USB DAC status", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(ID, n);
        String a = intent == null ? null : intent.getAction();
        if (ACT_STOP.equals(a)) {
            Auto.prefs(this).edit().putBoolean(Auto.K_ON, false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        am.unregisterAudioDeviceCallback(cb);
        am.registerAudioDeviceCallback(cb, h);
        if (ACT_RUN.equals(a)) trigger(true);
        else if (ACT_REPOST.equals(a)) { lastKey = ""; refresh(); }
        else onDacChanged();
        h.removeCallbacks(poll);
        h.postDelayed(poll, POLL_MS);
        return START_STICKY;
    }

    /** One automatic run per DAC connection (device id) and per boot: restarts of the service/app never re-run it. */
    boolean alreadyHandled(AudioDeviceInfo d) {
        int boot = android.provider.Settings.Global.getInt(getContentResolver(), "boot_count", 0);
        String key = d.getId() + "@" + boot;
        return key.equals(Auto.prefs(this).getString("auto_handled", ""));
    }

    void markHandled(AudioDeviceInfo d) {
        int boot = android.provider.Settings.Global.getInt(getContentResolver(), "boot_count", 0);
        Auto.prefs(this).edit().putString("auto_handled", d.getId() + "@" + boot).apply();
    }

    void onDacChanged() {
        AudioDeviceInfo d = Auto.usbSink(this);
        dacName = Auto.deviceName(d);
        if (d == null) {
            quality = new Quality();
            lastAction = "Waiting for a USB DAC";
            refresh();
            return;
        }
        if (alreadyHandled(d)) {
            lastAction = Auto.prefs(this).getString(Auto.K_STATE, "DAC connected");
            refresh();
            return;
        }
        markHandled(d);
        lastAction = "DAC detected: " + dacName;
        refresh();
        trigger(false);
    }

    void trigger(boolean force) {
        if (pending != null) h.removeCallbacks(pending);
        pending = () -> {
            long now = System.currentTimeMillis();
            if (running || (!force && now - lastRun < COOLDOWN_MS)) return;
            if (!force && Auto.usbSink(this) == null) return;
            running = true;
            lastRun = now;
            lastAction = "Applying settings...";
            refresh();
            io.execute(() -> {
                String s;
                try { s = Auto.onPlugged(this); } catch (Exception e) { s = "Failed: " + e.getMessage(); }
                final String fs = s;
                if (fs.startsWith("No root")) Auto.prefs(this).edit().remove("auto_handled").apply(); // retry on next event
                // the restart makes the audio stack re-announce devices: make sure it doesn't re-trigger
                lastRun = System.currentTimeMillis();
                running = false;
                h.post(() -> {
                    lastAction = fs + " (" + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + ")";
                    Auto.prefs(this).edit().putString(Auto.K_STATE, lastAction).apply();
                    refresh();
                });
            });
        };
        h.postDelayed(pending, force ? 0 : DEBOUNCE_MS);
    }

    Runnable pending;

    final Runnable poll = new Runnable() {
        @Override public void run() {
            if (Auto.usbSink(WatchService.this) != null && !running) {
                io.execute(() -> {
                    Root.Result r = Root.sh("sh " + Root.MOD + "/system/bin/usbaudio-status 2>/dev/null", 8);
                    Quality q = Quality.parse(r.out);
                    h.post(() -> { quality = q; refresh(); });
                });
            } else if (Auto.usbSink(WatchService.this) == null && quality.live) {
                quality = new Quality();
                refresh();
            }
            h.postDelayed(this, POLL_MS);
        }
    };

    void refresh() {
        String key = quality.headline() + "|" + dacName + "|" + lastAction + "|" + quality.rate;
        if (key.equals(lastKey)) return;
        lastKey = key;
        nm.notify(ID, build());
    }

    PendingIntent act(String action, int code) {
        Intent i = new Intent(this, WatchService.class).setAction(action);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    Notification build() {
        String profile = Auto.profileOf(Auto.prefs(this));
        String sub = (dacName.isEmpty() ? "No USB DAC" : dacName)
                + (profile.isEmpty() ? "" : "  -  SRC " + profile.toUpperCase(java.util.Locale.US));
        String head = dacName.isEmpty() ? "Waiting for USB DAC" : quality.headline();

        RemoteViews small = new RemoteViews(getPackageName(), R.layout.notif_small);
        small.setTextViewText(R.id.n_title, head);
        small.setTextViewText(R.id.n_sub, sub);

        RemoteViews big = new RemoteViews(getPackageName(), R.layout.notif_big);
        big.setTextViewText(R.id.n_title, head);
        big.setTextViewText(R.id.n_sub, sub);
        big.setTextViewText(R.id.n_action, lastAction);
        Bitmap wave = Quality.waveBitmap(640, 120, quality.rate, 0xFFFF9A1F);
        big.setImageViewBitmap(R.id.n_wave, wave);

        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent po = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(head)
                .setContentText(sub)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(po)
                .setStyle(new Notification.DecoratedCustomViewStyle())
                .setCustomContentView(small)
                .setCustomBigContentView(big)
                .setDeleteIntent(act(ACT_REPOST, 3));
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (am != null) am.unregisterAudioDeviceCallback(cb);
        io.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
