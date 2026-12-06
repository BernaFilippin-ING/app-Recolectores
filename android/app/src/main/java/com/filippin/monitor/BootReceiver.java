package com.filippin.monitor;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Restaura el rastreo GPS y la sincronización offline tras reiniciar el dispositivo
 * o actualizar la aplicación. Si Android 14+ bloquea el inicio de FGS de ubicación desde
 * BOOT_COMPLETED, publica una notificación de recuperación inmediata de 1 toque.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";
    private static final String RECOVERY_CHANNEL_ID = "TrackingRecoveryChannel";
    private static final int RECOVERY_NOTIFICATION_ID = 2;

    public static boolean shouldRestoreOnAction(String action, boolean isActiveSession) {
        if (!isActiveSession || action == null) {
            return false;
        }
        return "android.intent.action.BOOT_COMPLETED".equals(action)
                || "android.intent.action.MY_PACKAGE_REPLACED".equals(action);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        TrackingStateStore stateStore = new TrackingStateStore(context);

        if (LocalDatabase.getInstance(context).getPendingCount() > 0) {
            SyncWorker.enqueueSync(context);
        }

        if (!shouldRestoreOnAction(action, stateStore.isActive())) {
            return;
        }

        WatchdogWorker.schedule(context);

        boolean hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!hasFine && !hasCoarse) {
            showRecoveryNotification(context, stateStore.getCamion());
            return;
        }

        Intent serviceIntent = new Intent(context, TrackingService.class);
        serviceIntent.setAction(stateStore.isPaused() ? TrackingService.ACTION_PAUSE : TrackingService.ACTION_START);
        serviceIntent.putExtra("recorridoId", stateStore.getRecorridoId());
        serviceIntent.putExtra("sessionId", stateStore.getSessionId());
        serviceIntent.putExtra("camion", stateStore.getCamion());
        serviceIntent.putExtra("vehiculoId", stateStore.getVehiculoId());
        serviceIntent.putExtra("fecha", stateStore.getFecha());
        serviceIntent.putExtra("firestoreBaseUrl", stateStore.getFirestoreBaseUrl());

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent);
            } else {
                context.startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.w(TAG, "FGS bloqueado tras reinicio; mostrando notificación de recuperación: " + e.getMessage());
            showRecoveryNotification(context, stateStore.getCamion());
        }
    }

    private static void showRecoveryNotification(Context context, String camion) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    RECOVERY_CHANNEL_ID,
                    "Recuperación de Recorrido",
                    NotificationManager.IMPORTANCE_HIGH
            );
            manager.createNotificationChannel(channel);
        }

        Intent openAppIntent = new Intent(context, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, openAppIntent, flags);

        String body = (camion != null && !camion.isEmpty())
                ? camion + " tiene un turno activo. Tocá para reanudar el rastreo GPS."
                : "Tenés un turno activo. Tocá para reanudar el rastreo GPS.";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, RECOVERY_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Turno activo tras reinicio")
                .setContentText(body)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent);

        manager.notify(RECOVERY_NOTIFICATION_ID, builder.build());
    }
}
