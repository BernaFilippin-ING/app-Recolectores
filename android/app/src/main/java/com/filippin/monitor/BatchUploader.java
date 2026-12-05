package com.filippin.monitor;

import java.util.List;

/**
 * Abstracción para subir lotes ordenados de puntos GPS al backend.
 */
public interface BatchUploader {
    SyncResult uploadBatch(List<GpsPoint> orderedBatch);

    final class SyncResult {
        public final int statusCode;
        public final boolean success;
        public final boolean retryable;
        public final String errorMessage;

        public SyncResult(int statusCode, boolean success, boolean retryable, String errorMessage) {
            this.statusCode = statusCode;
            this.success = success;
            this.retryable = retryable;
            this.errorMessage = errorMessage;
        }
    }
}
