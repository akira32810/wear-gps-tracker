package com.jlterminator.weargpstracker;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground service that uses AlarmManager.setExactAndAllowWhileIdle()
 * to wake the watch from Doze mode on schedule and grab GPS.
 *
 * AlarmManager fires a broadcast that restarts the service with
 * ALARM_TRIGGER flag, which then grabs GPS and reschedules the next alarm.
 */
public class GpsTrackerService extends Service {

    private static final String TAG = "GpsTracker";
    private static final String SERVER_URL = "https://strivetechies.com/gps";
    private static final int NOTIFICATION_ID = 1;
    private static final String CHANNEL_ID = "gps_tracker_channel";
    private static final int ALARM_REQUEST_CODE = 9999;

    public static final String EXTRA_INTERVAL_MIN = "interval_min";
    public static final String EXTRA_TEST_NOW = "test_now";
    public static final String EXTRA_ALARM_TRIGGER = "alarm_trigger";

    // Shared state for UI
    public static volatile boolean isRunning = false;
    public static volatile String lastSentInfo = "Not sent yet";
    private static long currentIntervalMs = 5 * 60 * 1000L; // default 5 min

    private Handler handler;
    private PowerManager.WakeLock wakeLock;
    private ExecutorService executor;
    private GpsHelper gpsHelper;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        executor = Executors.newSingleThreadExecutor();
        gpsHelper = new GpsHelper(this);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JLTerminator::GpsTracker");

        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Get interval from intent (set by UI)
        if (intent != null && intent.hasExtra(EXTRA_INTERVAL_MIN)) {
            int minutes = intent.getIntExtra(EXTRA_INTERVAL_MIN, 5);
            currentIntervalMs = minutes * 60 * 1000L;
            Log.i(TAG, "Interval set to " + minutes + " minutes");
        }

        // Start as foreground service
        Notification notification = buildNotification("Tracking — interval " + (currentIntervalMs / 60000) + " min");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        boolean isAlarmTrigger = intent != null && intent.getBooleanExtra(EXTRA_ALARM_TRIGGER, false);
        boolean isTestNow = intent != null && intent.getBooleanExtra(EXTRA_TEST_NOW, false);

        if (isTestNow) {
            Log.i(TAG, "Manual test requested");
            grabAndSendGps();
        } else if (isAlarmTrigger) {
            Log.i(TAG, "Alarm triggered — grabbing GPS");
            grabAndSendGps();
        } else {
            // Initial start — grab GPS immediately and schedule next alarm
            isRunning = true;
            grabAndSendGps();
        }

        // Schedule next alarm (unless this was just a test)
        if (!isTestNow) {
            scheduleNextAlarm();
        }

        return START_STICKY;
    }

    /**
     * Schedule the next GPS grab using AlarmManager.setExactAndAllowWhileIdle().
     * This wakes the CPU from Doze mode.
     */
    private void scheduleNextAlarm() {
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);

        Intent intent = new Intent(this, GpsTrackerService.class);
        intent.putExtra(EXTRA_ALARM_TRIGGER, true);
        intent.putExtra(EXTRA_INTERVAL_MIN, (int) (currentIntervalMs / 60000));

        PendingIntent pendingIntent = PendingIntent.getService(
            this, ALARM_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        long triggerAt = SystemClock.elapsedRealtime() + currentIntervalMs;

        // Use setExactAndAllowWhileIdle — can wake from Doze mode
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent);

        Log.i(TAG, "Next alarm scheduled in " + (currentIntervalMs / 1000) + " seconds");
    }

    /**
     * Cancel any pending alarms
     */
    private void cancelAlarm() {
        AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        Intent intent = new Intent(this, GpsTrackerService.class);
        PendingIntent pendingIntent = PendingIntent.getService(
            this, ALARM_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.cancel(pendingIntent);
        Log.i(TAG, "Alarm cancelled");
    }

    private void grabAndSendGps() {
        Log.i(TAG, "Grabbing GPS...");

        // Acquire wakelock during GPS acquisition (up to 60s)
        if (!wakeLock.isHeld()) {
            wakeLock.acquire(60000);
        }

        gpsHelper.getLocation(new GpsHelper.LocationCallback() {
            @Override
            public void onLocation(double lat, double lon, float accuracy) {
                String coords = String.format(java.util.Locale.US, "%.7f,%.7f", lat, lon);
                lastSentInfo = coords;
                Log.i(TAG, "GPS acquired: " + coords + " (acc=" + accuracy + "m)");

                sendToServer(coords);

                if (wakeLock != null && wakeLock.isHeld()) {
                    wakeLock.release();
                }
            }

            @Override
            public void onError(String message) {
                Log.e(TAG, "GPS error: " + message);
                lastSentInfo = "Error: " + message;
                if (wakeLock != null && wakeLock.isHeld()) {
                    wakeLock.release();
                }
            }
        });
    }

    private void sendToServer(String latlon) {
        executor.execute(() -> {
            try {
                String urlStr = SERVER_URL + "?lat=" + java.net.URLEncoder.encode(latlon, "UTF-8") + "&source=watch";
                Log.i(TAG, "Sending to: " + urlStr);

                java.net.URL url = new java.net.URL(urlStr);
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);

                int responseCode = conn.getResponseCode();
                Log.i(TAG, "Server response: " + responseCode);

                conn.disconnect();
            } catch (Exception e) {
                Log.e(TAG, "Send failed: " + e.getMessage());
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "GPS Tracker",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("GPS location tracking service");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String text) {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder
                .setContentTitle("GPS Tracker")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setPriority(Notification.PRIORITY_HIGH)
                .build();
    }

    /**
     * Called from UI to trigger an immediate GPS ping + send.
     */
    public static void triggerTestNow(Context context) {
        Intent intent = new Intent(context, GpsTrackerService.class);
        intent.putExtra(EXTRA_TEST_NOW, true);
        context.startForegroundService(intent);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Restart service if swiped away
        Intent restartIntent = new Intent(this, GpsTrackerService.class);
        restartIntent.putExtra(EXTRA_INTERVAL_MIN, (int) (currentIntervalMs / 60000));
        startForegroundService(restartIntent);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        cancelAlarm();
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        if (gpsHelper != null) {
            gpsHelper.cleanup();
        }
        if (executor != null) {
            executor.shutdown();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
