package com.filippin.monitor;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class SyncCoordinatorTest {

    private static class InMemoryPointStore implements PointStore {
        final List<GpsPoint> points = new ArrayList<>();

        void add(GpsPoint p) {
            points.add(p);
        }

        @Override
        public List<GpsPoint> getPendingBatch(int limit) {
            List<GpsPoint> sorted = new ArrayList<>(points);
            Collections.sort(sorted, Comparator.comparingLong((GpsPoint p) -> p.ts).thenComparingLong(p -> p.id));
            int end = Math.min(limit, sorted.size());
            return new ArrayList<>(sorted.subList(0, end));
        }

        @Override
        public int deletePointsByIds(List<Long> ids) {
            int removed = 0;
            for (int i = points.size() - 1; i >= 0; i--) {
                if (ids.contains(points.get(i).id)) {
                    points.remove(i);
                    removed++;
                }
            }
            return removed;
        }

        @Override
        public int getPendingCount() {
            return points.size();
        }
    }

    @Test
    public void syncAllPending_uploadsInStrictTimestampOrderAndBatchesOf50() {
        InMemoryPointStore store = new InMemoryPointStore();
        // Insertamos 120 puntos en orden inverso para verificar que el ordenamiento por ts ASC funciona
        for (int i = 120; i >= 1; i--) {
            store.add(new GpsPoint(
                    i,
                    -37.32 + i * 0.0001,
                    -59.13 + i * 0.0001,
                    5f, 2f, "20:00",
                    1700000000000L + i * 1000L,
                    "rec_1", "sess_1", "Camión 2", "camion_2", "2026-12-05"
            ));
        }

        List<Integer> batchSizes = new ArrayList<>();
        List<Long> uploadedTimestamps = new ArrayList<>();
        BatchUploader uploader = batch -> {
            batchSizes.add(batch.size());
            for (GpsPoint p : batch) {
                uploadedTimestamps.add(p.ts);
            }
            return new BatchUploader.SyncResult(200, true, false, null);
        };

        SyncCoordinator coordinator = new SyncCoordinator(store, uploader, 50);
        SyncCoordinator.Outcome outcome = coordinator.syncAllPending();

        assertEquals(SyncCoordinator.Outcome.SUCCESS, outcome);
        assertEquals(0, store.getPendingCount());
        assertEquals(java.util.Arrays.asList(50, 50, 20), batchSizes);
        assertEquals(120, uploadedTimestamps.size());
        for (int i = 1; i < uploadedTimestamps.size(); i++) {
            assertTrue(uploadedTimestamps.get(i - 1) < uploadedTimestamps.get(i));
        }
    }

    @Test
    public void syncAllPending_preservesRemainingPointsAndReturnsRetryOnTransientFailure() {
        InMemoryPointStore store = new InMemoryPointStore();
        for (int i = 1; i <= 75; i++) {
            store.add(new GpsPoint(
                    i, -37.32, -59.13, 5f, 1f, "20:00",
                    1700000000000L + i * 1000L,
                    "rec_1", "sess_1", "Camión 1", "camion_1", "2026-12-05"
            ));
        }

        AtomicInteger attempt = new AtomicInteger(0);
        BatchUploader flakyUploader = batch -> {
            if (attempt.incrementAndGet() == 1) {
                return new BatchUploader.SyncResult(200, true, false, null);
            }
            return new BatchUploader.SyncResult(503, false, true, "Service Unavailable");
        };

        SyncCoordinator coordinator = new SyncCoordinator(store, flakyUploader, 50);
        SyncCoordinator.Outcome outcome = coordinator.syncAllPending();

        assertEquals(SyncCoordinator.Outcome.RETRY, outcome);
        // El primer lote (50) se borró; los 25 restantes siguen intactos para reintento exponencial
        assertEquals(25, store.getPendingCount());
        assertEquals(1700000051000L, store.getPendingBatch(1).get(0).ts);
    }
}
