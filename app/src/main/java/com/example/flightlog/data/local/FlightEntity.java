package com.example.flightlog.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Представление записи о полёте в базе. Дата хранится в формате ISO: гггг-мм-дд. */
@Entity(tableName = "flights", indices = {@Index("flightDate")})
public class FlightEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String flightDate = "";

    /** true — день (Д), false — ночь (Н). */
    public boolean isDay;
    public boolean isBp;
    public int flightCount;
    public int durationMinutes;
    public long createdAt;
    public long updatedAt;
}
