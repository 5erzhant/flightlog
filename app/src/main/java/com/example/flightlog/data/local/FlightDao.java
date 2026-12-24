package com.example.flightlog.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/** Запросы к записям о полётах. Вызывать методы следует в фоновом потоке. */
@Dao
public interface FlightDao {
    @Query("SELECT COUNT(*) FROM flights")
    int countFlights();

    @Query("DELETE FROM flights")
    int clearFlights();

    @Insert
    long insert(FlightEntity flight);

    @Update
    int update(FlightEntity flight);

    @Query("DELETE FROM flights WHERE id = :id")
    int deleteById(long id);

    @Query("DELETE FROM flights WHERE id IN (:ids)")
    int deleteByIds(List<Long> ids);

    @Query("SELECT * FROM flights WHERE id = :id LIMIT 1")
    FlightEntity getById(long id);

    @Query("SELECT * FROM flights ORDER BY flightDate, id")
    List<FlightEntity> getAll();

    @Query("SELECT * FROM flights WHERE flightDate = :date ORDER BY id")
    List<FlightEntity> getForDate(String date);

    @Query("SELECT * FROM flights WHERE flightDate >= :fromDate AND flightDate <= :toDate ORDER BY flightDate, id")
    List<FlightEntity> getForDateRange(String fromDate, String toDate);

    @Query("SELECT DISTINCT flightDate FROM flights ORDER BY flightDate")
    List<String> getDatesWithFlights();
}
