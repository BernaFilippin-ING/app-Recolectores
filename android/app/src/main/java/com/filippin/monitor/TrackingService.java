package com.filippin.monitor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class TrackingService extends Service {
    private static final String TAG = "TrackingService";
    private static final String CHANNEL_ID = "TrackingChannel";
    private LocationManager locationManager;
    private LocalDatabase db;
    private Location lastLocation = null;
    private String sessionId = "";
    private String camion = "";

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            if (location == null) return;
            // Filtro de inmovilidad (> 5 metros)
            if (lastLocation != null && lastLocation.distanceTo(location) < 5.0f) {
                return;
            }
            lastLocation = location;

            new Thread(() -> {
                String hora = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(location.getTime()));
                db.insertPoint(location.getLatitude(), location.getLongitude(), location.getAccuracy(), hora, location.getTime(), sessionId, camion);
            }).start();
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {}
        @Override
        public void onProviderEnabled(String provider) {}
        @Override
        public void onProviderDisabled(String provider) {}
    };

    @Override
    public void onCreate() {
        super.onCreate();
        db = new LocalDatabase(this);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            sessionId = intent.getStringExtra("sessionId");
            camion = intent.getStringExtra("camion");
        }
        
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Recorrido Activo")
                .setContentText("Enviando ubicación en segundo plano")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
        
        startForeground(1, notification);
        startLocationUpdates();
        
        return START_STICKY; // Resistencia al Doze Mode
    }

    private void startLocationUpdates() {
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 5f, locationListener);
        } catch (SecurityException e) {
            Log.e(TAG, "Faltan permisos de ubicacion", e);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (locationManager != null) {
            locationManager.removeUpdates(locationListener);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID, "Tracking Service", NotificationManager.IMPORTANCE_DEFAULT);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(serviceChannel);
        }
    }
}
