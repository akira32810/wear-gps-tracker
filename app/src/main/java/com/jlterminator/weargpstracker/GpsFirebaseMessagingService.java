package com.jlterminator.weargpstracker;

import android.content.Context;
import android.util.Log;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import android.content.Intent;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.OutputStream;

/**
 * FCM service — receives silent push notifications from the server.
 * When a push with data "action=get_gps" arrives, it triggers
 * a GPS grab and sends coordinates to the server — even if the
 * app is not open.
 */
public class GpsFirebaseMessagingService extends FirebaseMessagingService {

    private static final String TAG = "GpsFCM";

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        Log.i(TAG, "FCM message received from: " + remoteMessage.getFrom());

        String action = "";
        if (remoteMessage.getData().size() > 0) {
            action = remoteMessage.getData().get("action");
            Log.i(TAG, "Action: " + action);
        }

        if ("get_gps".equals(action)) {
            // Start the GPS service to grab location and send to server
            Intent intent = new Intent(this, GpsTrackerService.class);
            intent.putExtra(GpsTrackerService.EXTRA_TEST_NOW, true);
            startForegroundService(intent);
        }
    }

    @Override
    public void onNewToken(String token) {
        Log.i(TAG, "New FCM token: " + token);
        // Register token with server
        registerTokenWithServer(token);
    }

    /**
     * Send the FCM token to our server so it can push to this watch.
     */
    public static void registerTokenWithServer(String token) {
        new Thread(() -> {
            try {
                URL url = new URL("https://strivetechies.com/register_fcm");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                String body = "{\"token\":\"" + token + "\"}";
                OutputStream os = conn.getOutputStream();
                os.write(body.getBytes());
                os.flush();
                os.close();

                int response = conn.getResponseCode();
                Log.i(TAG, "Token registered with server: " + response);
                conn.disconnect();
            } catch (Exception e) {
                Log.e(TAG, "Token registration failed: " + e.getMessage());
            }
        }).start();
    }
}
