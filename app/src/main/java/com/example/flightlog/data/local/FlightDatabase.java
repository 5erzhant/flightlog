package com.example.flightlog.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/** Локальная база Room. Получить её можно через {@link #getInstance(Context)}. */
@Database(entities = {FlightEntity.class}, version = 1, exportSchema = false)
public abstract class FlightDatabase extends RoomDatabase {
    private static volatile FlightDatabase instance;

    public abstract FlightDao flightDao();

    public static FlightDatabase getInstance(Context context) {
        FlightDatabase current = instance;
        if (current == null) {
            synchronized (FlightDatabase.class) {
                current = instance;
                if (current == null) {
                    current = Room.databaseBuilder(context.getApplicationContext(),
                            FlightDatabase.class, "flight_log.db").build();
                    instance = current;
                }
            }
        }
        return current;
    }
}
