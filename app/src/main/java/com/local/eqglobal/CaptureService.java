package com.local.eqglobal;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

public class CaptureService extends Service {

    public static final String ACTION_START = "com.local.eqglobal.action.START";
    public static final String ACTION_STOP = "com.local.eqglobal.action.STOP";
    public static final String EXTRA_CODE = "extra_code";
    public static final String EXTRA_DATA = "extra_data";

    public static volatile boolean running = false;
    public static volatile String lastError = null;

    private static final String TAG = "EQGlobalService";
    private static final String CHANNEL = "eqglobal";
    private static final int NID = 2001;

    private MediaProjection projection;
    private Thread worker;
    private volatile boolean active;
    private AudioRecord record;
    private AudioTrack track;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NID, n);
        }

        if (intent != null && intent.hasExtra(EXTRA_DATA) && !active) {
            int code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED);
            Intent data = intent.getParcelableExtra(EXTRA_DATA);
            startCapture(code, data);
        }
        return START_STICKY;
    }

    private void startCapture(int code, Intent data) {
        try {
            MediaProjectionManager mgr = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mgr == null || data == null) {
                lastError = "没有拿到录屏授权";
                stopSelf();
                return;
            }
            projection = mgr.getMediaProjection(code, data);
            if (projection == null) {
                lastError = "录屏授权失效，请重试";
                stopSelf();
                return;
            }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopSelf();
                }
            }, new Handler(Looper.getMainLooper()));

            active = true;
            running = true;
            lastError = null;
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    loop();
                }
            }, "eq-capture");
            worker.start();
        } catch (Exception e) {
            Log.e(TAG, "start failed", e);
            lastError = "启动失败：" + e.getClass().getSimpleName();
            stopSelf();
        }
    }

    private void loop() {
        try {
            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build();

            int minBuf = AudioRecord.getMinBufferSize(Eq.SR, AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (minBuf < 0) {
                minBuf = 16384;
            }

            record = new AudioRecord.Builder()
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(Eq.SR)
                            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                            .build())
                    .setBufferSizeInBytes(Math.max(minBuf * 2, 32768))
                    .setAudioPlaybackCaptureConfig(cfg)
                    .build();

            int outMin = AudioTrack.getMinBufferSize(Eq.SR, AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (outMin < 0) {
                outMin = 16384;
            }
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(Eq.SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(Math.max(outMin * 2, 32768))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();

            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                lastError = "录音初始化失败（可能被系统拒绝内录）";
                stopSelf();
                return;
            }

            record.startRecording();
            track.play();

            short[] buf = new short[2048 * 2];
            while (active) {
                int n = record.read(buf, 0, buf.length);
                if (n <= 0) {
                    continue;
                }
                Eq.process(buf, n);
                AudioTrack t = track;
                if (t != null) {
                    t.write(buf, 0, n);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "loop failed", e);
            lastError = "处理失败：" + e.getClass().getSimpleName();
        } finally {
            releaseAudio();
            running = false;
            active = false;
        }
    }

    private void releaseAudio() {
        try {
            if (record != null) {
                record.stop();
                record.release();
                record = null;
            }
        } catch (Exception ignored) {
        }
        try {
            if (track != null) {
                track.stop();
                track.release();
                track = null;
            }
        } catch (Exception ignored) {
        }
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "全局音效",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent spi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("全局音效运行中")
                .setContentText("抖音 / 视频 / 音乐的声音都会经过 EQ")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                        "停止", spi).build())
                .build();
    }

    @Override
    public void onDestroy() {
        active = false;
        running = false;
        releaseAudio();
        Thread w = worker;
        worker = null;
        if (w != null && w != Thread.currentThread()) {
            try {
                w.join(400);
            } catch (InterruptedException ignored) {
            }
        }
        if (projection != null) {
            try {
                projection.stop();
            } catch (Exception ignored) {
            }
            projection = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
