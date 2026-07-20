package com.filippin.monitor;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class LocalDatabase extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "tracking_db";
    private static final int DATABASE_VERSION = 1;
    public static final String TABLE_POINTS = "gps_points";

    public LocalDatabase(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_POINTS + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "lat REAL, lng REAL, accuracy REAL, " +
                "hora TEXT, ts INTEGER, sessionId TEXT, camion TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_POINTS);
        onCreate(db);
    }

    public void insertPoint(double lat, double lng, float accuracy, String hora, long ts, String sessionId, String camion) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("lat", lat);
        values.put("lng", lng);
        values.put("accuracy", accuracy);
        values.put("hora", hora);
        values.put("ts", ts);
        values.put("sessionId", sessionId);
        values.put("camion", camion);
        db.insert(TABLE_POINTS, null, values);
        db.close();
    }
}
