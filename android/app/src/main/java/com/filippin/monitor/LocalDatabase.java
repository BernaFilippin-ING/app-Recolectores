package com.filippin.monitor;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/**
 * Base de datos SQLite Singleton thread-safe para buffering offline-first de puntos GPS.
 * No cierra la conexión tras cada operación para evitar condiciones de carrera entre hilos.
 */
public class LocalDatabase extends SQLiteOpenHelper implements PointStore {
    private static final String DATABASE_NAME = "tracking_db";
    private static final int DATABASE_VERSION = 2;
    public static final String TABLE_POINTS = "gps_points";
    private static final String IDX_PENDING = "idx_gps_points_pending";

    private static volatile LocalDatabase instance;

    public static LocalDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (LocalDatabase.class) {
                if (instance == null) {
                    instance = new LocalDatabase(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public LocalDatabase(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_POINTS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "lat REAL, " +
                "lng REAL, " +
                "accuracy REAL, " +
                "speed REAL DEFAULT 0, " +
                "hora TEXT, " +
                "ts INTEGER, " +
                "recorridoId TEXT, " +
                "sessionId TEXT, " +
                "camion TEXT, " +
                "vehiculoId TEXT, " +
                "fecha TEXT, " +
                "synced INTEGER DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS " + IDX_PENDING + " ON " + TABLE_POINTS + "(synced, ts, id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_POINTS);
            onCreate(db);
        }
    }

    public long insertPoint(
            double lat,
            double lng,
            float accuracy,
            float speed,
            String hora,
            long ts,
            String recorridoId,
            String sessionId,
            String camion,
            String vehiculoId,
            String fecha
    ) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("lat", lat);
        values.put("lng", lng);
        values.put("accuracy", accuracy);
        values.put("speed", speed);
        values.put("hora", hora != null ? hora : "");
        values.put("ts", ts);
        values.put("recorridoId", recorridoId != null ? recorridoId : "");
        values.put("sessionId", sessionId != null ? sessionId : "");
        values.put("camion", camion != null ? camion : "");
        values.put("vehiculoId", (vehiculoId != null && !vehiculoId.isEmpty())
                ? vehiculoId
                : TrackingConfig.normalizeVehicleId(camion));
        values.put("fecha", fecha != null ? fecha : "");
        values.put("synced", 0);
        return db.insert(TABLE_POINTS, null, values);
    }

    @Override
    public List<GpsPoint> getPendingBatch(int limit) {
        List<GpsPoint> batch = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String[] cols = {
                "id", "lat", "lng", "accuracy", "speed", "hora", "ts",
                "recorridoId", "sessionId", "camion", "vehiculoId", "fecha"
        };
        try (Cursor cursor = db.query(
                TABLE_POINTS,
                cols,
                "synced = 0",
                null,
                null,
                null,
                "ts ASC, id ASC",
                String.valueOf(Math.max(1, limit))
        )) {
            while (cursor.moveToNext()) {
                batch.add(new GpsPoint(
                        cursor.getLong(0),
                        cursor.getDouble(1),
                        cursor.getDouble(2),
                        cursor.getFloat(3),
                        cursor.getFloat(4),
                        cursor.getString(5),
                        cursor.getLong(6),
                        cursor.getString(7),
                        cursor.getString(8),
                        cursor.getString(9),
                        cursor.getString(10),
                        cursor.getString(11)
                ));
            }
        }
        return batch;
    }

    @Override
    public int deletePointsByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        int deleted = 0;
        db.beginTransaction();
        try {
            StringBuilder placeholders = new StringBuilder();
            String[] args = new String[ids.size()];
            for (int i = 0; i < ids.size(); i++) {
                if (i > 0) placeholders.append(',');
                placeholders.append('?');
                args[i] = String.valueOf(ids.get(i));
            }
            deleted = db.delete(TABLE_POINTS, "id IN (" + placeholders + ")", args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return deleted;
    }

    @Override
    public int getPendingCount() {
        SQLiteDatabase db = this.getReadableDatabase();
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_POINTS + " WHERE synced = 0", null)) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0);
            }
            return 0;
        }
    }
}
