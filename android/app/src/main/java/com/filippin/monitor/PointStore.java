package com.filippin.monitor;

import java.util.List;

/**
 * Abstracción de almacenamiento local ordenado de puntos GPS pendientes de sincronizar.
 */
public interface PointStore {
    List<GpsPoint> getPendingBatch(int limit);
    int deletePointsByIds(List<Long> ids);
    int getPendingCount();
}
