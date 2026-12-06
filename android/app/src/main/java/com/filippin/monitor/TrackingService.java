package com.filippin.monitor;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground Service de ubicación con persistencia en TrackingStateStore, buffering en SQLite
 * en hilo secundario, filtro de inmovilidad de 5m y disparo de SyncWorker por lotes.
 */
public class TrackingService extends Service {
    public static final String ACTION_START = "com.filippin.monitor.action.START";
    public static final String ACTION_PAUSE = "com.filippin.monitor.action.PAUSE";
    public static final String ACTION_RESUME = "com.filippin.monitor.action.RESUME";
    public static final String ACTION_STOP = "com.filippin.monitor.action.STOP";

    private static final String TAG = "TrackingService";
    private static final String CHANNEL_ID = "TrackingChannel";
    private static final int NOTIFICATION_ID = 1;

    private static volatile boolean running = false;
    private static volatile LocationUpdateCallback locationCallback = null;

    public interface LocationUpdateCallback {
        void onLocationCaptured(
                double lat,
                double lng,
                float accuracy,
                float speed,
                String hora,
                long ts,
                int batteryLevel,
                boolean batteryCharging,
                int pendingSyncCount
        );
    }

    public static boolean isRunning() {
        return running;
    }

    public static void setLocationUpdateCallback(@Nullable LocationUpdateCallback callback) {
        locationCallback = callback;
    }

    private LocationManager locationManager;
    private LocalDatabase db;
    private TrackingStateStore stateStore;
    private ExecutorService dbExecutor;
    private Location lastLocation = null;

    private String recorridoId = "";
    private String sessionId = "";
    private String camion = "";
    private String vehiculoId = "";
    private String fecha = "";
    private boolean paused = false;

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            if (location == null || paused) return;

            final double lat = location.getLatitude();
            final double lng = location.getLongitude();
            final float accuracy = location.hasAccuracy() ? location.getAccuracy() : 0f;
            final float speed = location.hasSpeed() ? location.getSpeed() : 0f;
            final long ts = location.getTime() > 0 ? location.getTime() : System.currentTimeMillis();

            boolean hasPrev = lastLocation != null || stateStore.hasLastLocation();
            double prevLat = lastLocation != null ? lastLocation.getLatitude() : stateStore.getLastLat();
            double prevLng = lastLocation != null ? lastLocation.getLongitude() : stateStore.getLastLng();
            long prevTs = lastLocation != null
                    ? (lastLocation.getTime() > 0 ? lastLocation.getTime() : ts)
                    : stateStore.getLastTs();

            TrackingConfig.PointRejectionReason reason = TrackingConfig.evaluatePoint(
                    hasPrev, prevLat, prevLng, prevTs, lat, lng, accuracy, ts);

            if (reason != TrackingConfig.PointRejectionReason.ACCEPTED) {
                if (reason == TrackingConfig.PointRejectionReason.LOW_ACCURACY
                        || reason == TrackingConfig.PointRejectionReason.UNREALISTIC_SPEED) {
                    if (dbExecutor != null && !dbExecutor.isShutdown()) {
                        dbExecutor.execute(() -> stateStore.incrementFilteredCount());
                    }
                    Log.d(TAG, "Punto GPS descartado por calidad (" + reason + "): acc=" + accuracy);
                }
                return;
            }
            lastLocation = location;

            final BatteryHelper.BatterySnapshot battery = BatteryHelper.readBattery(TrackingService.this);
            final String hora = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ts));
            final String pointFecha = (fecha != null && !fecha.isEmpty())
                    ? fecha
                    : new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date(ts));
            final String recId = recorridoId;
            final String sessId = sessionId;
            final String cam = camion;
            final String vehId = (vehiculoId != null && !vehiculoId.isEmpty())
                    ? vehiculoId
                    : TrackingConfig.normalizeVehicleId(cam);

            if (dbExecutor != null && !dbExecutor.isShutdown()) {
                dbExecutor.execute(() -> {
                    int pendingCount = 0;
                    try {
                        db.insertPoint(
                                lat, lng, accuracy, speed, hora, ts,
                                recId, sessId, cam, vehId, pointFecha,
                                battery.level, battery.charging
                        );
                        stateStore.saveLastLocation(lat, lng, accuracy, ts);
                        stateStore.saveLastBattery(battery.level, battery.charging);
                        SyncWorker.enqueueSync(TrackingService.this);
                        pendingCount = db.getPendingCount();
                    } catch (Exception e) {
                        Log.e(TAG, "Error guardando punto GPS en SQLite", e);
                    }

                    LocationUpdateCallback cb = locationCallback;
                    if (cb != null) {
                        cb.onLocationCaptured(
                                lat, lng, accuracy, speed, hora, ts,
                                battery.level, battery.charging, pendingCount
                        );
                    }
                });
            }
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
        db = LocalDatabase.getInstance(this);
        stateStore = new TrackingStateStore(this);
        dbExecutor = Executors.newSingleThreadExecutor();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            stopLocationUpdates();
            stateStore.clearActiveSession();
            WatchdogWorker.cancel(this);
            SyncWorker.enqueueSync(this);
            running = false;
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent != null && intent.hasExtra("camion")) {
            recorridoId = safeExtra(intent, "recorridoId", stateStore.getRecorridoId());
            sessionId = safeExtra(intent, "sessionId", stateStore.getSessionId());
            camion = safeExtra(intent, "camion", stateStore.getCamion());
            vehiculoId = safeExtra(intent, "vehiculoId", TrackingConfig.normalizeVehicleId(camion));
            fecha = safeExtra(intent, "fecha", stateStore.getFecha());
            String baseUrl = safeExtra(intent, "firestoreBaseUrl", stateStore.getFirestoreBaseUrl());
            stateStore.saveActiveSession(recorridoId, sessionId, camion, vehiculoId, fecha, baseUrl);
        } else {
            if (!stateStore.isActive()) {
                running = false;
                stopSelf();
                return START_NOT_STICKY;
            }
            recorridoId = stateStore.getRecorridoId();
            sessionId = stateStore.getSessionId();
            camion = stateStore.getCamion();
            vehiculoId = stateStore.getVehiculoId();
            fecha = stateStore.getFecha();
        }

        if (ACTION_PAUSE.equals(action)) {
            paused = true;
            stateStore.setPaused(true);
        } else if (ACTION_RESUME.equals(action) || ACTION_START.equals(action)) {
            paused = false;
            stateStore.setPaused(false);
        } else {
            paused = stateStore.isPaused();
        }

        if (!hasLocationPermission()) {
            Log.e(TAG, "Permiso de ubicacion no concedido; deteniendo servicio.");
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notification = buildNotification();
        int fgType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType);
        running = true;

        if (paused) {
            stopLocationUpdates();
        } else {
            startLocationUpdates();
        }
        WatchdogWorker.schedule(this);

        return START_STICKY;
    }

    private Notification buildNotification() {
        String title = paused ? "Recorrido en Pausa" : "Recorrido Activo";
        String body = (camion != null && !camion.isEmpty())
                ? camion + (paused ? " — rastreo pausado" : " — registrando ubicación en segundo plano")
                : (paused ? "Rastreo pausado" : "Enviando ubicación en segundo plano");

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(body)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
    }

    private boolean hasLocationPermission() {
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        return fine || coarse;
    }

    private void startLocationUpdates() {
        if (locationManager == null || !hasLocationPermission()) return;
        try {
            locationManager.removeUpdates(locationListener);
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        TrackingConfig.GPS_INTERVAL_MS,
                        TrackingConfig.MIN_DISTANCE_METERS,
                        locationListener
                );
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        TrackingConfig.GPS_INTERVAL_MS * 2,
                        TrackingConfig.MIN_DISTANCE_METERS * 2,
                        locationListener
                );
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Faltan permisos de ubicacion", e);
        }
    }

    private void stopLocationUpdates() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (Exception e) {
                Log.w(TAG, "Error removiendo updates de ubicacion", e);
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopLocationUpdates();
        if (dbExecutor != null) {
            dbExecutor.shutdown();
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID, "Tracking Service", NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(serviceChannel);
            }
        }
    }

    private static String safeExtra(Intent intent, String key, String fallback) {
        String val = intent.getStringExtra(key);
        return (val != null && !val.isEmpty()) ? val : (fallback != null ? fallback : "");
    }
}
