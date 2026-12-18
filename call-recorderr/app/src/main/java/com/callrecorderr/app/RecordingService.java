package com.callrecorderr.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class RecordingService extends Service {
    static final String ACTION_START = "com.callrecorderr.app.START_RECORD";
    static final String ACTION_STOP = "com.callrecorderr.app.STOP_RECORD";
    static final String EXTRA_CALL = "call";
    static final String EXTRA_STOP_WHEN_CALL_ENDS = "stop_when_call_ends";
    public static volatile boolean recording = false;
    public static volatile boolean callRecording = false;
    public static volatile boolean stopWhenCallEnds = false;

    public static volatile long startedAt = 0;
    // Monitors the actual input signal. Zero/low amplitudes can indicate muted
    // capture, although silence can also mean the surroundings are quiet.
    public static volatile int liveAmplitude = 0;
    public static volatile int audioSamples = 0;
    public static volatile int signalSamples = 0;
    public static volatile String lastAudioResult = "No recording analysed yet";
    private final Handler audioHandler = new Handler(Looper.getMainLooper());
    private final Runnable audioMonitor = new Runnable() {
        @Override public void run() {
            if (recorder == null || !recording) return;
            try {
                int amplitude = recorder.getMaxAmplitude();
                liveAmplitude = amplitude;
                audioSamples++;
                if (amplitude > 500) signalSamples++;
                if (callRecording && audioSamples >= 10 && signalSamples == 0) {
                    lastAudioResult = "No microphone sound detected during call; Android may be blocking it";
                } else if (signalSamples > 0) {
                    lastAudioResult = "Microphone sound detected (does not guarantee both caller voices)";
                }
            } catch (Exception e) {
                lastAudioResult = "Microphone signal monitoring unavailable";
            }
            audioHandler.postDelayed(this, 900);
        }
    };

    private static final int NOTIFICATION_ID = 2401;
    private static final String CHANNEL = "active_recording";
    private MediaRecorder recorder;
    private File currentFile;

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Ongoing recording",
                NotificationManager.IMPORTANCE_LOW));
    }

    public static void begin(Activity activity, boolean call, boolean stopOnCallEnd) {
        Intent intent = new Intent(activity, RecordingService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_CALL, call);
        intent.putExtra(EXTRA_STOP_WHEN_CALL_ENDS, stopOnCallEnd);
        try { activity.startForegroundService(intent); }
        catch (Exception e) {
            android.widget.Toast.makeText(activity, "Android prevented recording from starting.",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    public static void end(Context context) {
        try { context.stopService(new Intent(context, RecordingService.class)); }
        catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf(); return START_NOT_STICKY;
        }
        if (recording || recorder != null) return START_NOT_STICKY;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            stopSelf(); return START_NOT_STICKY;
        }

        callRecording = intent != null && intent.getBooleanExtra(EXTRA_CALL, false);
        stopWhenCallEnds = intent != null && intent.getBooleanExtra(EXTRA_STOP_WHEN_CALL_ENDS, false);
        liveAmplitude = 0;
        audioSamples = 0;
        signalSamples = 0;
        lastAudioResult = "Measuring microphone sound…";
        try {
            Notification notification = notification();
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTIFICATION_ID, notification);
            File dir = new File(getFilesDir(), "recordings");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Storage error");
            String name = (callRecording ? "CALL_" : "REC_") +
                    new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                    .format(new Date()) + ".m4a";
            currentFile = new File(dir, name);
            recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(this) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(currentFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            startedAt = SystemClock.elapsedRealtime();
            recording = true;
            audioHandler.postDelayed(audioMonitor, 750);
        } catch (Exception e) {
            release(false);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        Intent launch = new Intent(this, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 11, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, RecordingService.class).setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 12, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Call Recorderr · recording")
                .setContentText("Microphone capture in progress · Tap to view")
                .setContentIntent(content)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(null, "Stop & save", stopIntent).build())
                .build();
    }

    private void release(boolean save) {
        audioHandler.removeCallbacks(audioMonitor);
        int checked = audioSamples;
        int heard = signalSamples;
        boolean call = callRecording;
        File finishedFile = currentFile;
        boolean valid = false;
        if (recorder != null) {
            try { recorder.stop(); valid = true; } catch (Exception ignored) {}
            try { recorder.reset(); } catch (Exception ignored) {}
            recorder.release();
            recorder = null;
        }
        if ((!save || !valid) && currentFile != null) currentFile.delete();
        if (save && valid && finishedFile != null) {
            String finding = checked < 3
                ? "Audio signal not checked (short recording)"
                : heard == 0
                    ? "No sound detected. Android may have silenced the microphone."
                    : "Microphone sound detected. Other caller audio not guaranteed.";
            lastAudioResult = finding;
            getSharedPreferences("audio_diagnostics", MODE_PRIVATE).edit()
                    .putString(finishedFile.getName(), finding)
                    .putString("latest", finding).apply();
        } else if (!valid) {
            lastAudioResult = "Could not save the audio recording.";
        }
        currentFile = null;
        recording = false;
        callRecording = false;
        stopWhenCallEnds = false;
        startedAt = 0;
    }

    @Override public void onDestroy() {
        release(true);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
