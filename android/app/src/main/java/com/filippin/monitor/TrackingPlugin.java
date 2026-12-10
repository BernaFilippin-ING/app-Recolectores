package com.filippin.monitor;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(
        name = "TrackingPlugin",
        permissions = {
                @Permission(
                        alias = "location",
                        strings = {
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                        }
                ),
                @Permission(
                        alias = "backgroundLocation",
                        strings = {
                                Manifest.permission.ACCESS_BACKGROUND_LOCATION
                        }
                ),
                @Permission(
                        alias = "notifications",
                        strings = {
                                Manifest.permission.POST_NOTIFICATIONS
                        }
                )
        }
)
public class TrackingPlugin extends Plugin {
    private ExecutorService bridgeExecutor;

    @Override
    public void load() {
        super.load();
        bridgeExecutor = Executors.newSingleThreadExecutor();
        TrackingService.setLocationUpdateCallback((lat, lng, accuracy, speed, hora, ts, batteryLevel, batteryCharging, pendingSyncCount) -> {
            JSObject payload = new JSObject();
            payload.put("lat", lat);
            payload.put("lng", lng);
            payload.put("precision", Math.round(accuracy));
            payload.put("accuracy", accuracy);
            payload.put("speed", speed);
            payload.put("hora", hora);
            payload.put("ts", ts);
            payload.put("batteryLevel", batteryLevel);
            payload.put("batteryCharging", batteryCharging);
            payload.put("pendingSyncCount", pendingSyncCount);
            notifyListeners("locationUpdate", payload);
        });
    }

    @Override
    protected void handleOnDestroy() {
        TrackingService.setLocationUpdateCallback(null);
        if (bridgeExecutor != null) {
            bridgeExecutor.shutdown();
        }
        super.handleOnDestroy();
    }

    @PluginMethod
    public void requestTrackingPermissions(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "onForegroundLocationResult");
            return;
        }
        continueAfterForegroundLocation(call);
    }

    @PermissionCallback
    private void onForegroundLocationResult(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            resolvePermissionStatus(call);
            return;
        }
        continueAfterForegroundLocation(call);
    }

    private void continueAfterForegroundLocation(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "onNotificationResult");
            return;
        }
        requestBackgroundLocationIfNeeded(call);
    }

    @PermissionCallback
    private void onNotificationResult(PluginCall call) {
        requestBackgroundLocationIfNeeded(call);
    }

    private void requestBackgroundLocationIfNeeded(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && getPermissionState("location") == PermissionState.GRANTED
                && getPermissionState("backgroundLocation") != PermissionState.GRANTED) {
            requestPermissionForAlias("backgroundLocation", call, "onBackgroundLocationResult");
            return;
        }
        resolvePermissionStatus(call);
    }

    @PermissionCallback
    private void onBackgroundLocationResult(PluginCall call) {
        resolvePermissionStatus(call);
    }

    private void resolvePermissionStatus(PluginCall call) {
        JSObject ret = new JSObject();
        boolean fineGranted = getPermissionState("location") == PermissionState.GRANTED;
        boolean bgGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || getPermissionState("backgroundLocation") == PermissionState.GRANTED;
        boolean notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || getPermissionState("notifications") == PermissionState.GRANTED;

        ret.put("fineLocation", fineGranted);
        ret.put("backgroundLocation", bgGranted);
        ret.put("notifications", notifGranted);
        call.resolve(ret);
    }

    @PluginMethod
    public void startTracking(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            call.reject("LOCATION_PERMISSION_REQUIRED");
            return;
        }

        String recorridoId = call.getString("recorridoId", "");
        String sessionId = call.getString("sessionId", "");
        String camion = call.getString("camion", "");
        String fecha = call.getString("fecha", "");
        String firestoreBaseUrl = call.getString("firestoreBaseUrl", TrackingConfig.DEFAULT_FIRESTORE_BASE_URL);
        String vehiculoId = TrackingConfig.normalizeVehicleId(camion);

        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        serviceIntent.setAction(TrackingService.ACTION_START);
        serviceIntent.putExtra("recorridoId", recorridoId);
        serviceIntent.putExtra("sessionId", sessionId);
        serviceIntent.putExtra("camion", camion);
        serviceIntent.putExtra("vehiculoId", vehiculoId);
        serviceIntent.putExtra("fecha", fecha);
        serviceIntent.putExtra("firestoreBaseUrl", firestoreBaseUrl);

        startServiceCompat(serviceIntent);

        JSObject ret = new JSObject();
        ret.put("status", "started");
        ret.put("vehiculoId", vehiculoId);
        call.resolve(ret);
    }

    @PluginMethod
    public void pauseTracking(PluginCall call) {
        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        serviceIntent.setAction(TrackingService.ACTION_PAUSE);
        startServiceCompat(serviceIntent);

        JSObject ret = new JSObject();
        ret.put("status", "paused");
        call.resolve(ret);
    }

    @PluginMethod
    public void resumeTracking(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            call.reject("LOCATION_PERMISSION_REQUIRED");
            return;
        }
        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        serviceIntent.setAction(TrackingService.ACTION_RESUME);
        startServiceCompat(serviceIntent);

        JSObject ret = new JSObject();
        ret.put("status", "resumed");
        call.resolve(ret);
    }

    @PluginMethod
    public void stopTracking(PluginCall call) {
        Intent serviceIntent = new Intent(getContext(), TrackingService.class);
        serviceIntent.setAction(TrackingService.ACTION_STOP);
        if (TrackingService.isRunning()) {
            startServiceCompat(serviceIntent);
        } else {
            new TrackingStateStore(getContext()).clearActiveSession();
            WatchdogWorker.cancel(getContext());
            SyncWorker.enqueueSync(getContext());
        }

        JSObject ret = new JSObject();
        ret.put("status", "stopped");
        call.resolve(ret);
    }

    @PluginMethod
    public void syncNow(PluginCall call) {
        SyncWorker.enqueueSync(getContext());
        JSObject ret = new JSObject();
        ret.put("status", "enqueued");
        call.resolve(ret);
    }

    @PluginMethod
    public void getTrackingStatus(PluginCall call) {
        if (bridgeExecutor == null || bridgeExecutor.isShutdown()) {
            bridgeExecutor = Executors.newSingleThreadExecutor();
        }
        bridgeExecutor.execute(() -> {
            TrackingStateStore store = new TrackingStateStore(getContext());
            int pendingCount = LocalDatabase.getInstance(getContext()).getPendingCount();
            BatteryHelper.BatterySnapshot battery = BatteryHelper.readBattery(getContext());
            int batteryLevel = battery.level >= 0 ? battery.level : store.getLastBatteryLevel();
            boolean batteryCharging = battery.level >= 0 ? battery.charging : store.isLastBatteryCharging();

            JSObject ret = new JSObject();
            String locationEngine = TrackingService.isRunning()
                    ? TrackingService.getActiveLocationEngine()
                    : store.getLocationEngine();
            ret.put("running", TrackingService.isRunning());
            ret.put("locationEngine", locationEngine);
            ret.put("active", store.isActive());
            ret.put("paused", store.isPaused());
            ret.put("recorridoId", store.getRecorridoId());
            ret.put("camion", store.getCamion());
            ret.put("vehiculoId", store.getVehiculoId());
            ret.put("pendingSyncCount", pendingCount);
            ret.put("batteryLevel", batteryLevel);
            ret.put("batteryCharging", batteryCharging);
            ret.put("ignoringBatteryOptimizations", BatteryHelper.isIgnoringBatteryOptimizations(getContext()));
            ret.put("filteredPointsCount", store.getFilteredCount());
            if (store.hasLastLocation()) {
                JSObject lastLoc = new JSObject();
                lastLoc.put("lat", store.getLastLat());
                lastLoc.put("lng", store.getLastLng());
                lastLoc.put("precision", Math.round(store.getLastAccuracy()));
                lastLoc.put("ts", store.getLastTs());
                ret.put("ultimaUbicacion", lastLoc);
            }
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void openBatteryOptimizationSettings(PluginCall call) {
        boolean opened = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + getContext().getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                opened = true;
            } catch (Exception e) {
                try {
                    Intent fallback = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(fallback);
                    opened = true;
                } catch (Exception ignored) {
                    opened = false;
                }
            }
        } else {
            opened = true;
        }
        JSObject ret = new JSObject();
        ret.put("opened", opened);
        call.resolve(ret);
    }

    private void startServiceCompat(Intent serviceIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getContext().startForegroundService(serviceIntent);
        } else {
            getContext().startService(serviceIntent);
        }
    }
}
