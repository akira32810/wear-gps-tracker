package com.jlterminator.weargpstracker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Restarts the GPS tracking service after watch reboot.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            // Check if tracking was previously enabled
            SharedPreferences prefs = context.getSharedPreferences("gps_tracker", Context.MODE_PRIVATE);
            boolean wasRunning = prefs.getBoolean("was_running", false);
            int interval = prefs.getInt("interval_min", 30);

            if (wasRunning) {
                Intent serviceIntent = new Intent(context, GpsTrackerService.class);
                serviceIntent.putExtra("interval_min", interval);
                context.startForegroundService(serviceIntent);
            }
        }
    }
}
