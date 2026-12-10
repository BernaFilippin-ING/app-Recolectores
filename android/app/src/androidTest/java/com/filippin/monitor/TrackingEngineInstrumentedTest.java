package com.filippin.monitor;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.WorkManager;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Tests instrumentados reales ejecutados dentro del SO Android (Pixel 8 / API 34).
 * Verifica SQLite concurrente, batería, TrackingService ForegroundService tipo location
 * y sincronización HTTP real contra el Firestore Local Emulator en 10.0.2.2:8080.
 */
@RunWith(AndroidJUnit4.class)
public class TrackingEngineInstrumentedTest {
    private static final String EMULATOR_BASE_URL = "http://10.0.2.2:8080";
    private Context appContext;

    @Before
    public void setUp() throws Exception {
        appContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        WorkManager.getInstance(appContext).cancelAllWork().getResult().get(5, TimeUnit.SECONDS);
        clearPendingPoints();
    }

    private void clearPendingPoints() {
        LocalDatabase db = LocalDatabase.getInstance(appContext);
        while (true) {
            List<GpsPoint> batch = db.getPendingBatch(200);
            if (batch.isEmpty()) break;
            List<Long> ids = new ArrayList<>(batch.size());
            for (GpsPoint p : batch) ids.add(p.id);
            db.deletePointsByIds(ids);
        }
    }

    private void grantRuntimePermissions() {
        String pkg = appContext.getPackageName();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(pkg, Manifest.permission.ACCESS_FINE_LOCATION);
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(pkg, Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .grantRuntimePermission(pkg, Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Test
    public void testPackageComponentsAndNoUnusedPluginService() throws Exception {
        PackageManager pm = appContext.getPackageManager();
        String pkg = appContext.getPackageName();

        assertEquals("com.filippin.monitor", pkg);
        assertNotNull(pm.getServiceInfo(new ComponentName(pkg, TrackingService.class.getName()), 0));
        assertNotNull(pm.getReceiverInfo(new ComponentName(pkg, BootReceiver.class.getName()), 0));

        boolean unusedServiceExists = true;
        try {
            pm.getServiceInfo(
                    new ComponentName(pkg, "com.equimaps.capacitor_background_geolocation.BackgroundGeolocationService"),
                    0
            );
        } catch (PackageManager.NameNotFoundException expected) {
            unusedServiceExists = false;
        }
        assertFalse("BackgroundGeolocationService no debe estar registrado", unusedServiceExists);
    }

    @Test
    public void testLocalDatabaseConcurrentWritesAndOrderedBatchDeletion() throws Exception {
        LocalDatabase db = LocalDatabase.getInstance(appContext);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch latch = new CountDownLatch(60);
        AtomicReference<Throwable> error = new AtomicReference<>();

        long baseTs = 1765000000000L;
        for (int i = 0; i < 60; i++) {
            final int idx = 59 - i; // insertar fuera de orden cronológico
            pool.execute(() -> {
                try {
                    db.insertPoint(
                            -37.3217 + idx * 0.0001,
                            -59.1332 + idx * 0.0001,
                            6.5f,
                            3.2f,
                            "12:30",
                            baseTs + idx * 5000L,
                            "rec_conc_test",
                            "sess_conc",
                            "Camión 3",
                            "camion_3",
                            "2026-12-07",
                            85,
                            true
                    );
                } catch (Throwable t) {
                    error.compareAndSet(null, t);
                } finally {
                    latch.countDown();
                }
            });
        }

        assertTrue("Timeout esperando escrituras concurrentes", latch.await(15, TimeUnit.SECONDS));
        pool.shutdown();
        assertNull("No debe haber errores de concurrencia SQLite", error.get());
        assertEquals(60, db.getPendingCount());

        List<GpsPoint> firstBatch = db.getPendingBatch(50);
        assertEquals(50, firstBatch.size());
        assertEquals(85, firstBatch.get(0).batteryLevel);
        assertTrue(firstBatch.get(0).batteryCharging);
        for (int i = 1; i < firstBatch.size(); i++) {
            assertTrue("Los puntos deben salir ordenados por ts ASC",
                    firstBatch.get(i - 1).ts <= firstBatch.get(i).ts);
        }

        List<Long> idsToDelete = new ArrayList<>();
        for (GpsPoint p : firstBatch) idsToDelete.add(p.id);
        assertEquals(50, db.deletePointsByIds(idsToDelete));
        assertEquals(10, db.getPendingCount());
        clearPendingPoints();
    }

    @Test
    public void testTrackingStateStoreAndBatteryHelper() {
        TrackingStateStore store = new TrackingStateStore(appContext);
        store.saveActiveSession("rec_state_1", "sess_1", "Camión 2", "camion_2", "2026-12-07", EMULATOR_BASE_URL);
        assertTrue(store.isActive());
        assertFalse(store.isPaused());
        assertEquals("camion_2", store.getVehiculoId());
        assertEquals(EMULATOR_BASE_URL, store.getFirestoreBaseUrl());

        store.setPaused(true);
        assertTrue(store.isPaused());
        store.saveLastLocation(-37.3217, -59.1332, 7.0f, 1765000010000L);
        store.saveLastBattery(72, false);
        store.incrementFilteredCount();
        assertTrue(store.hasLastLocation());
        assertEquals(-37.3217, store.getLastLat(), 0.00001);
        assertEquals(72, store.getLastBatteryLevel());
        assertEquals(1, store.getFilteredCount());

        BatteryHelper.BatterySnapshot bat = BatteryHelper.readBattery(appContext);
        assertTrue("BatteryHelper debe leer porcentaje válido en emulador, fue: " + bat.level,
                bat.level >= 0 && bat.level <= 100);

        store.clearActiveSession();
        assertFalse(store.isActive());
        assertFalse(store.hasLastLocation());
    }

    @Test
    public void testTrackingServiceForegroundLifecycle() throws Exception {
        grantRuntimePermissions();
        TrackingStateStore store = new TrackingStateStore(appContext);

        Intent startIntent = new Intent(appContext, TrackingService.class);
        startIntent.setAction(TrackingService.ACTION_START);
        startIntent.putExtra("recorridoId", "rec_fgs_test");
        startIntent.putExtra("sessionId", "sess_fgs");
        startIntent.putExtra("camion", "Camión 3");
        startIntent.putExtra("vehiculoId", "camion_3");
        startIntent.putExtra("fecha", "2026-12-07");
        startIntent.putExtra("firestoreBaseUrl", EMULATOR_BASE_URL);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.startForegroundService(startIntent);
        } else {
            appContext.startService(startIntent);
        }

        waitUntil(() -> TrackingService.isRunning(), 5000);
        assertTrue("TrackingService debe quedar corriendo en primer plano", TrackingService.isRunning());
        assertTrue(store.isActive());
        assertFalse(store.isPaused());
        waitUntil(() -> TrackingConfig.ENGINE_FUSED.equals(TrackingService.getActiveLocationEngine()), 5000);
        assertEquals("Pixel 8 con Play Services debe usar FusedLocationProviderClient",
                TrackingConfig.ENGINE_FUSED, TrackingService.getActiveLocationEngine());
        assertEquals(TrackingConfig.ENGINE_FUSED, store.getLocationEngine());

        Intent pauseIntent = new Intent(appContext, TrackingService.class);
        pauseIntent.setAction(TrackingService.ACTION_PAUSE);
        appContext.startService(pauseIntent);
        waitUntil(store::isPaused, 5000);
        assertTrue("TrackingService debe reflejar estado pausado", store.isPaused());
        waitUntil(() -> TrackingConfig.ENGINE_NONE.equals(TrackingService.getActiveLocationEngine()), 5000);
        assertEquals("Al pausar se deben desacoplar los listeners de ubicación",
                TrackingConfig.ENGINE_NONE, TrackingService.getActiveLocationEngine());

        Intent resumeIntent = new Intent(appContext, TrackingService.class);
        resumeIntent.setAction(TrackingService.ACTION_RESUME);
        appContext.startService(resumeIntent);
        waitUntil(() -> !store.isPaused(), 5000);
        assertFalse("TrackingService debe reanudar desde pausa", store.isPaused());
        waitUntil(() -> TrackingConfig.ENGINE_FUSED.equals(TrackingService.getActiveLocationEngine()), 5000);
        assertEquals("Al reanudar debe reactivar FusedLocationProviderClient",
                TrackingConfig.ENGINE_FUSED, TrackingService.getActiveLocationEngine());

        Intent fallbackIntent = new Intent(appContext, TrackingService.class);
        fallbackIntent.setAction(TrackingService.ACTION_START);
        fallbackIntent.putExtra(TrackingService.EXTRA_FORCE_LOCATION_MANAGER, true);
        appContext.startService(fallbackIntent);
        waitUntil(() -> TrackingConfig.ENGINE_LOCATION_MANAGER.equals(TrackingService.getActiveLocationEngine()), 5000);
        assertEquals("Cuando Fused no está disponible o se fuerza fallback debe usar LocationManager",
                TrackingConfig.ENGINE_LOCATION_MANAGER, TrackingService.getActiveLocationEngine());
        assertEquals(TrackingConfig.ENGINE_LOCATION_MANAGER, store.getLocationEngine());

        Intent stopIntent = new Intent(appContext, TrackingService.class);
        stopIntent.setAction(TrackingService.ACTION_STOP);
        appContext.startService(stopIntent);
        waitUntil(() -> !TrackingService.isRunning(), 5000);
        assertFalse("TrackingService debe detenerse con ACTION_STOP", TrackingService.isRunning());
        assertFalse(store.isActive());
        assertEquals(TrackingConfig.ENGINE_NONE, TrackingService.getActiveLocationEngine());
        assertEquals(TrackingConfig.ENGINE_NONE, store.getLocationEngine());
        WorkManager.getInstance(appContext).cancelAllWork().getResult().get(5, TimeUnit.SECONDS);
    }

    @Test
    public void testEndToEndSyncFromDeviceToLocalFirestoreEmulator() throws Exception {
        LocalDatabase db = LocalDatabase.getInstance(appContext);
        String recId = "2026-12-07_Camion3_androidTest";
        long ts1 = 1765001001000L;
        long ts2 = 1765001006000L;

        db.insertPoint(-37.3217, -59.1332, 7.0f, 3.0f, "12:31", ts1, recId, "sess_e2e", "Camión 3", "camion_3", "2026-12-07", 81, false);
        db.insertPoint(-37.3212, -59.1328, 6.0f, 4.5f, "12:32", ts2, recId, "sess_e2e", "Camión 3", "camion_3", "2026-12-07", 80, false);
        assertEquals(2, db.getPendingCount());

        FirestoreBatchClient client = new FirestoreBatchClient(EMULATOR_BASE_URL);
        SyncCoordinator coordinator = new SyncCoordinator(db, client, TrackingConfig.SYNC_BATCH_SIZE);
        SyncCoordinator.Outcome outcome = coordinator.syncAllPending();

        assertEquals("SyncCoordinator debe subir al Firestore Emulator en 10.0.2.2:8080", SyncCoordinator.Outcome.SUCCESS, outcome);
        assertEquals("La cola SQLite debe quedar vacía tras sincronizar", 0, db.getPendingCount());

        String liveDocUrl = EMULATOR_BASE_URL
                + "/v1/projects/" + TrackingConfig.FIREBASE_PROJECT_ID
                + "/databases/(default)/documents/live_status/camion_3";
        String liveJson = httpGet(liveDocUrl);
        assertTrue("live_status/camion_3 debe contener última latitud -37.3212", liveJson.contains("-37.3212"));
        assertTrue("live_status/camion_3 debe contener batteryLevel 80", liveJson.contains("\"80\""));

        String histDocUrl = EMULATOR_BASE_URL
                + "/v1/projects/" + TrackingConfig.FIREBASE_PROJECT_ID
                + "/databases/(default)/documents/rutas_historial/camion_3/2026-12-07/" + ts2;
        String histJson = httpGet(histDocUrl);
        assertTrue("rutas_historial debe contener el punto sincronizado", histJson.contains(recId));
    }

    private interface Condition {
        boolean check();
    }

    private static void waitUntil(Condition cond, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.check()) return;
            Thread.sleep(100);
        }
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        int code = conn.getResponseCode();
        assertEquals("GET " + urlStr + " debe responder 200", 200, code);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }
}
