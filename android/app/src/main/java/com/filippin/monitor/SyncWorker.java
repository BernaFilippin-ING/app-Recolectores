package com.filippin.monitor;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.util.concurrent.TimeUnit;

/**
 * Worker de sincronización por lotes (offline-first) hacia Firestore con retroceso exponencial.
 */
public class SyncWorker extends Worker {
    private static final String TAG = "SyncWorker";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    public static void enqueueSync(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(TrackingConfig.SYNC_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        LocalDatabase db = LocalDatabase.getInstance(ctx);
        TrackingStateStore stateStore = new TrackingStateStore(ctx);
        FirestoreBatchClient client = new FirestoreBatchClient(stateStore.getFirestoreBaseUrl());
        SyncCoordinator coordinator = new SyncCoordinator(db, client, TrackingConfig.SYNC_BATCH_SIZE);

        Log.d(TAG, "Iniciando sincronizacion por lotes. Pendientes: " + db.getPendingCount());
        SyncCoordinator.Outcome outcome = coordinator.syncAllPending();

        switch (outcome) {
            case SUCCESS:
                return Result.success();
            case FAILURE:
                return Result.failure();
            case RETRY:
            default:
                return Result.retry();
        }
    }
}
