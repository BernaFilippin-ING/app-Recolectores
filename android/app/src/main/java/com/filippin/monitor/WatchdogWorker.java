package com.filippin.monitor;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

/**
 * Perro guardián periódico (WorkManager) que verifica que TrackingService siga vivo mientras
 * exista un recorrido activo y dispara sincronización pendiente si hay puntos en SQLite.
 */
public class WatchdogWorker extends Worker {
    private static final String TAG = "WatchdogWorker";

    public WatchdogWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    public static void schedule(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                WatchdogWorker.class, 15, TimeUnit.MINUTES)
                .build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(
                        TrackingConfig.WATCHDOG_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request
                );
    }

    public static void cancel(Context context) {
        WorkManager.getInstance(context.getApplicationContext())
                .cancelUniqueWork(TrackingConfig.WATCHDOG_WORK_NAME);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        TrackingStateStore stateStore = new TrackingStateStore(ctx);

        if (LocalDatabase.getInstance(ctx).getPendingCount() > 0) {
            SyncWorker.enqueueSync(ctx);
        }

        if (!stateStore.isActive()) {
            return Result.success();
        }

        if (!TrackingService.isRunning()) {
            boolean hasFine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
            boolean hasCoarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;

            if (!hasFine && !hasCoarse) {
                Log.w(TAG, "No se puede reiniciar TrackingService sin permisos de ubicacion");
                return Result.success();
            }

            Intent serviceIntent = new Intent(ctx, TrackingService.class);
            serviceIntent.setAction(stateStore.isPaused() ? TrackingService.ACTION_PAUSE : TrackingService.ACTION_START);
            serviceIntent.putExtra("recorridoId", stateStore.getRecorridoId());
            serviceIntent.putExtra("sessionId", stateStore.getSessionId());
            serviceIntent.putExtra("camion", stateStore.getCamion());
            serviceIntent.putExtra("vehiculoId", stateStore.getVehiculoId());
            serviceIntent.putExtra("fecha", stateStore.getFecha());
            serviceIntent.putExtra("firestoreBaseUrl", stateStore.getFirestoreBaseUrl());

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(serviceIntent);
                } else {
                    ctx.startService(serviceIntent);
                }
            } catch (Exception e) {
                Log.w(TAG, "No se pudo iniciar ForegroundService desde segundo plano: " + e.getMessage());
                return Result.retry();
            }
        }

        return Result.success();
    }
}
