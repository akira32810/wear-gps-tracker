package com.jlterminator.weargpstracker;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * Watch UI optimized for Pixel Watch 2 (450x450 round screen).
 * Uses BoxInsetLayout padding so content stays inside the circular area.
 * All text/buttons are centered and sized for a 1.2" display.
 */
public class MainActivity extends Activity {

    private TextView statusText;
    private Button toggleButton;
    private Button testButton;
    private Button[] intervalButtons;
    private boolean isTracking = false;

    private static final int[] INTERVALS = {1, 5, 10, 20, 60};
    private static final String[] LABELS = {"1m", "5m", "10m", "20m", "1h"};
    private int selectedInterval = 5;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences("gps_tracker", MODE_PRIVATE);
        selectedInterval = prefs.getInt("interval_min", 5);
        isTracking = prefs.getBoolean("was_running", false);

        // Status text — compact for round screen
        statusText = new TextView(this);
        statusText.setTextSize(12);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(40, 10, 40, 5);
        statusText.setMaxLines(4);

        // Interval label
        TextView intervalLabel = new TextView(this);
        intervalLabel.setTextSize(10);
        intervalLabel.setText("Interval");
        intervalLabel.setGravity(Gravity.CENTER);
        intervalLabel.setPadding(40, 5, 40, 3);

        // Interval buttons — small, horizontal row
        intervalButtons = new Button[5];
        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        intervalRow.setGravity(Gravity.CENTER);
        intervalRow.setPadding(30, 0, 30, 5);

        for (int i = 0; i < 5; i++) {
            final int mins = INTERVALS[i];
            intervalButtons[i] = new Button(this);
            intervalButtons[i].setText(LABELS[i]);
            intervalButtons[i].setTextSize(9);
            intervalButtons[i].setMinWidth(0);
            intervalButtons[i].setMinHeight(0);
            intervalButtons[i].setPadding(6, 4, 6, 4);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(1, 0, 1, 0);
            intervalButtons[i].setLayoutParams(lp);
            intervalButtons[i].setOnClickListener(v -> {
                selectedInterval = mins;
                saveInterval(mins);
                updateUI();
            });
            intervalRow.addView(intervalButtons[i]);
        }

        // Start/Stop button — large for easy tapping on watch
        toggleButton = new Button(this);
        toggleButton.setTextSize(14);
        toggleButton.setGravity(Gravity.CENTER);
        toggleButton.setPadding(20, 10, 20, 10);
        toggleButton.setOnClickListener(v -> toggleTracking());

        // Test button
        testButton = new Button(this);
        testButton.setText("TEST NOW");
        testButton.setTextSize(12);
        testButton.setGravity(Gravity.CENTER);
        testButton.setPadding(20, 8, 20, 8);
        testButton.setOnClickListener(v -> {
            testButton.setText("...");
            testButton.setEnabled(false);
            GpsTrackerService.triggerTestNow(this);
            testButton.postDelayed(() -> {
                testButton.setText("TEST NOW");
                testButton.setEnabled(true);
                updateUI();
            }, 6000);
        });

        // Build layout — vertical, centered
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(50, 30, 50, 30);
        layout.addView(statusText);
        layout.addView(intervalLabel);
        layout.addView(intervalRow);
        View spacer1 = new View(this);
        spacer1.setMinimumHeight(8);
        layout.addView(spacer1);
        layout.addView(toggleButton);
        View spacer2 = new View(this);
        spacer2.setMinimumHeight(5);
        layout.addView(spacer2);
        layout.addView(testButton);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(layout);
        setContentView(scroll);

        // Check permissions on startup
        checkAndRequestPermissions();

        // Request FCM token on startup
        requestFcmToken();

        updateUI();
    }

    private void requestFcmToken() {
        com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken()
            .addOnCompleteListener(task -> {
                if (!task.isSuccessful()) {
                    android.util.Log.w("GpsFCM", "Fetching FCM token failed", task.getException());
                    return;
                }
                String token = task.getResult();
                android.util.Log.i("GpsFCM", "FCM token: " + token);
                GpsFirebaseMessagingService.registerTokenWithServer(token);
            });
    }

    private void checkAndRequestPermissions() {
        java.util.List<String> needed = new java.util.ArrayList<>();

        // Location permissions
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
            }
        }

        // Request all at once
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 100);
        } else {
            // Location granted — check alarm permission
            checkAlarmPermission();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            boolean locationGranted = true;
            for (int i = 0; i < permissions.length; i++) {
                if (permissions[i].equals(Manifest.permission.ACCESS_FINE_LOCATION) && grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    locationGranted = false;
                }
            }
            if (locationGranted) {
                // Now check alarm permission
                checkAlarmPermission();
            } else {
                statusText.setText("GPS permission needed!\nPlease allow location access.");
            }
        }
    }

    private void checkAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (!alarmManager.canScheduleExactAlarms()) {
                // Need to send user to settings to grant exact alarm permission
                statusText.setText("Tap START,\nthen allow\n'Alarms & reminders'\npermission");

                // Show a button that opens the settings
                final Button alarmPermButton = new Button(this);
                alarmPermButton.setText("Allow Alarms");
                alarmPermButton.setTextSize(11);
                alarmPermButton.setOnClickListener(v -> {
                    Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    startActivity(intent);
                });

                // Add it temporarily below test button
                LinearLayout layout = (LinearLayout) ((ScrollView) statusText.getParent().getParent().getParent()).getChildAt(0);
                layout.addView(alarmPermButton);
            }
        }
    }

    private void saveInterval(int mins) {
        getSharedPreferences("gps_tracker", MODE_PRIVATE)
            .edit().putInt("interval_min", mins).apply();
    }

    private void toggleTracking() {
        Intent intent = new Intent(this, GpsTrackerService.class);
        intent.putExtra("interval_min", selectedInterval);
        if (!isTracking) {
            startForegroundService(intent);
            isTracking = true;
        } else {
            stopService(intent);
            isTracking = false;
        }
        getSharedPreferences("gps_tracker", MODE_PRIVATE)
            .edit().putBoolean("was_running", isTracking).apply();
        updateUI();
    }

    private void updateUI() {
        for (int i = 0; i < 4; i++) {
            if (INTERVALS[i] == selectedInterval) {
                intervalButtons[i].setBackgroundColor(0xFF4CAF50); // green
                intervalButtons[i].setTextColor(0xFFFFFFFF);
            } else {
                intervalButtons[i].setBackgroundColor(0xFF333333); // dark gray
                intervalButtons[i].setTextColor(0xFFAAAAAA);
            }
        }

        if (isTracking) {
            toggleButton.setText("STOP");
            toggleButton.setBackgroundColor(0xFFF44336); // red
            toggleButton.setTextColor(0xFFFFFFFF);
            statusText.setText("● TRACKING\n" + selectedInterval + " min\n" + GpsTrackerService.lastSentInfo);
        } else {
            toggleButton.setText("START");
            toggleButton.setBackgroundColor(0xFF4CAF50); // green
            toggleButton.setTextColor(0xFFFFFFFF);
            statusText.setText("○ OFF\n" + selectedInterval + " min");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isTracking = getSharedPreferences("gps_tracker", MODE_PRIVATE).getBoolean("was_running", false);
        updateUI();
    }
}
