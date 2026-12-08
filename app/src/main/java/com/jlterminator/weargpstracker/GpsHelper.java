package com.jlterminator.weargpstracker;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

/**
 * Helper class to get GPS location using Google Play Services
 * FusedLocationProviderClient — works on Wear OS.
 */
public class GpsHelper {

    public interface LocationCallback {
        void onLocation(double lat, double lon, float accuracy);
        void onError(String message);
    }

    private final FusedLocationProviderClient fusedClient;
    private final Context context;
    private com.google.android.gms.location.LocationCallback locationCallback;

    public GpsHelper(Context context) {
        this.context = context;
        this.fusedClient = LocationServices.getFusedLocationProviderClient(context);
    }

    @SuppressLint("MissingPermission")
    public void getLocation(LocationCallback callback) {
        // Check permission
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            callback.onError("No GPS permission");
            return;
        }

        // Try to get last known location first (fast)
        fusedClient.getLastLocation()
            .addOnSuccessListener(location -> {
                if (location != null && isLocationRecent(location)) {
                    // Last known location is fresh enough — use it
                    callback.onLocation(
                        location.getLatitude(),
                        location.getLongitude(),
                        location.getAccuracy()
                    );
                } else {
                    // Request a fresh location fix
                    requestFreshLocation(callback);
                }
            })
            .addOnFailureListener(e -> {
                // Fallback: request fresh location
                requestFreshLocation(callback);
            });
    }

    @SuppressLint("MissingPermission")
    private void requestFreshLocation(LocationCallback callback) {
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setMinUpdateIntervalMillis(2000)
            .setMaxUpdates(1)  // Just need one fix
            .build();

        locationCallback = new com.google.android.gms.location.LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                if (locationResult != null && locationResult.getLastLocation() != null) {
                    Location loc = locationResult.getLastLocation();
                    callback.onLocation(
                        loc.getLatitude(),
                        loc.getLongitude(),
                        loc.getAccuracy()
                    );
                } else {
                    callback.onError("No location fix");
                }
                // Clean up
                fusedClient.removeLocationUpdates(this);
            }
        };

        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());
    }

    private boolean isLocationRecent(Location location) {
        // Consider location fresh if less than 5 minutes old
        long ageMs = System.currentTimeMillis() - location.getTime();
        return ageMs < 5 * 60 * 1000;
    }

    public void cleanup() {
        if (locationCallback != null && fusedClient != null) {
            fusedClient.removeLocationUpdates(locationCallback);
        }
    }
}
