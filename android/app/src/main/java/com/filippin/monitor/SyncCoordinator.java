package com.filippin.monitor;

import java.util.ArrayList;
import java.util.List;

/**
 * Orquesta la lectura por lotes desde PointStore en orden cronológico (ts ASC),
 * la escritura por lotes a la nube y el borrado transaccional únicamente de los puntos confirmados.
 */
public class SyncCoordinator {
    public enum Outcome {
        SUCCESS,
        RETRY,
        FAILURE
    }

    private final PointStore store;
    private final BatchUploader uploader;
    private final int batchSize;

    public SyncCoordinator(PointStore store, BatchUploader uploader, int batchSize) {
        this.store = store;
        this.uploader = uploader;
        this.batchSize = Math.max(1, batchSize);
    }

    public Outcome syncAllPending() {
        while (true) {
            List<GpsPoint> batch = store.getPendingBatch(batchSize);
            if (batch == null || batch.isEmpty()) {
                return Outcome.SUCCESS;
            }

            BatchUploader.SyncResult result = uploader.uploadBatch(batch);
            if (result.success) {
                List<Long> ids = new ArrayList<>(batch.size());
                for (GpsPoint p : batch) {
                    ids.add(p.id);
                }
                store.deletePointsByIds(ids);
            } else {
                return result.retryable ? Outcome.RETRY : Outcome.FAILURE;
            }
        }
    }
}
