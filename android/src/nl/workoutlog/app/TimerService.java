package nl.workoutlog.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

/**
 * Rusttimer die doorloopt als het scherm uit is. De melding telt zelf af. Is de tijd om, dan vraagt de app kort
 * voorrang voor geluid: Android zet je muziek dan zachter en daarna vanzelf weer terug.
 */
public class TimerService extends Service {
    static final String START = "start", STOP = "stop", CANCEL = "cancel", PLUS = "plus";
    static final int ID = 1;
    static final String TAG = "Rusttimer";
    /** Zo lang blijft de muziek zachter. */
    static final long DUCK_MS = 3000;

    /** Tijdstip waarop de rust voorbij is, of 0 als er geen timer loopt. */
    static volatile long end = 0;
    /** Wordt aangeroepen als je de timer in de melding stopt of verlengt. */
    static volatile Runnable onChange;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    private boolean sound, duck;
    private String next = "";
    private PowerManager.WakeLock lock;
    private AudioFocusRequest focus;
    private AudioTrack track;

    private final Runnable check = new Runnable() {
        @Override public void run() {
            long left = end - System.currentTimeMillis();
            if (left > 0) handler.postDelayed(this, left); else finish();
        }
    };
    private final Runnable close = new Runnable() {
        @Override public void run() {
            quiet();
            stopForeground(STOP_FOREGROUND_DETACH);
            stopSelf();
        }
    };

    static void start(Context c, long until, boolean sound, boolean duck, String next) {
        end = until;
        c.startForegroundService(new Intent(c, TimerService.class).setAction(START)
                .putExtra("end", until).putExtra("sound", sound).putExtra("duck", duck).putExtra("next", next));
    }

    static void stop(Context c) {
        end = 0;
        c.getSystemService(NotificationManager.class).cancel(ID);
        c.startService(new Intent(c, TimerService.class).setAction(STOP));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        NotificationManager m = getSystemService(NotificationManager.class);
        NotificationChannel run = new NotificationChannel("loopt", "Rusttimer loopt", NotificationManager.IMPORTANCE_LOW);
        run.setShowBadge(false);
        NotificationChannel done = new NotificationChannel("klaar", "Rust voorbij", NotificationManager.IMPORTANCE_HIGH);
        done.setSound(null, null);
        done.enableVibration(false);
        done.setShowBadge(false);
        m.createNotificationChannel(run);
        m.createNotificationChannel(done);
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "workoutlog:rusttimer");
        lock.setReferenceCounted(false);
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String action = i == null ? STOP : i.getAction();
        handler.removeCallbacks(check);
        handler.removeCallbacks(close);
        quiet();
        if (START.equals(action)) {
            end = i.getLongExtra("end", 0);
            sound = i.getBooleanExtra("sound", true);
            duck = i.getBooleanExtra("duck", true);
            next = i.getStringExtra("next") == null ? "" : i.getStringExtra("next");
            count();
        } else if (PLUS.equals(action) && end > System.currentTimeMillis()) {
            end += 30000;
            count();
            changed();
        } else {
            end = 0;
            Log.i(TAG, "gestopt");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            if (CANCEL.equals(action)) changed();
        }
        return START_NOT_STICKY;
    }

    private void count() {
        show(running());
        lock.acquire(Math.max(0, end - System.currentTimeMillis()) + 15000);
        check.run();
    }

    private void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    private void show(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(ID, n);
    }

    private Notification.Builder base(String channel) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, channel).setSmallIcon(R.drawable.halter)
                .setColor(0xff1557c0).setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b;
    }

    private Notification running() {
        return base("loopt").setContentTitle("Rust").setContentText(next.isEmpty() ? "Tot je volgende set" : "Straks: " + next).setCategory(Notification.CATEGORY_STOPWATCH)
                .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true)
                .addAction(button(1, "Stoppen", CANCEL)).addAction(button(2, "+30 sec", PLUS)).build();
    }

    private Notification.Action button(int id, String text, String action) {
        return new Notification.Action.Builder(null, text, PendingIntent.getService(this, id,
                new Intent(this, TimerService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE)).build();
    }

    private void finish() {
        end = 0;
        show(base("klaar").setContentTitle("Rust voorbij").setContentText(next.isEmpty() ? "Tijd voor je volgende set" : next)
                .setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).setTimeoutAfter(10 * 60000).build());
        if (duck) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes).build();
            int r = getSystemService(AudioManager.class).requestAudioFocus(focus);
            Log.i(TAG, "voorrang voor geluid: " + (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "ja" : "nee"));
        }
        if (sound) beep();
        getSystemService(Vibrator.class).vibrate(VibrationEffect.createWaveform(new long[]{0, 300, 120, 300, 120, 500}, -1),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        Log.i(TAG, "klaar");
        handler.postDelayed(close, DUCK_MS);
    }

    /** Drie korte tonen, dezelfde als in de web-app. */
    private void beep() {
        int rate = 44100;
        short[] pcm = new short[(int) (rate * .8)];
        double[][] tones = {{0, 880}, {.28, 880}, {.56, 1175}};
        for (double[] t : tones) {
            int from = (int) (t[0] * rate), n = (int) (.2 * rate);
            for (int k = 0; k < n; k++) {
                double fade = Math.min(1, Math.min(k / (.01 * rate), (n - k) / (.04 * rate)));
                pcm[from + k] = (short) (Math.sin(2 * Math.PI * t[1] * k / rate) * fade * .6 * Short.MAX_VALUE);
            }
        }
        try {
            track = new AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
            track.write(pcm, 0, pcm.length);
            track.play();
        } catch (RuntimeException e) {
            Log.w(TAG, "piep lukt niet", e);
        }
    }

    /** Geluid stoppen en de muziek weer op normale sterkte laten komen. */
    private void quiet() {
        if (track != null) { track.release(); track = null; }
        if (focus != null) {
            getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
            focus = null;
            Log.i(TAG, "muziek terug");
        }
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        quiet();
        if (lock.isHeld()) lock.release();
        end = 0;
    }
}
