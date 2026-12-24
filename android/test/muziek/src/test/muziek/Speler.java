package test.muziek;

import android.app.*;
import android.content.Intent;
import android.media.*;
import android.os.IBinder;

public class Speler extends Service {
    private AudioTrack t;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int f, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("m", "Muziek", NotificationManager.IMPORTANCE_LOW));
        startForeground(7, new Notification.Builder(this, "m").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Testmuziek").build());
        AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        int r = getSystemService(AudioManager.class).requestAudioFocus(new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(a).setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                    @Override public void onAudioFocusChange(int c) { android.util.Log.i("Testmuziek", "focus " + c); }
                }).build());
        android.util.Log.i("Testmuziek", "gestart " + r);
        final short[] pcm = new short[44100];
        for (int k = 0; k < pcm.length; k++) pcm[k] = (short) (Math.sin(2 * Math.PI * 220 * k / 44100) * 8000);
        t = new AudioTrack.Builder().setAudioAttributes(a).setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
        t.write(pcm, 0, pcm.length);
        t.setLoopPoints(0, pcm.length, -1);
        t.play();
        return START_NOT_STICKY;
    }
}
