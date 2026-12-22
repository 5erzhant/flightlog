package com.example.flightlog.data.local;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;

import java.time.LocalDate;

/** Преобразует строки Room в модели приложения и обратно. */
public final class FlightMapper {
    private FlightMapper() { }

    public static Flight toDomain(FlightEntity entity) {
        FlightType type = entity.isDay ? FlightType.DAY : FlightType.NIGHT;
        return new Flight(entity.id, LocalDate.parse(entity.flightDate), type,
                entity.isBp, entity.flightCount, entity.durationMinutes);
    }

    public static FlightEntity toEntity(Flight flight, long createdAt, long updatedAt) {
        FlightEntity entity = new FlightEntity();
        entity.id = flight.getId();
        entity.flightDate = flight.getDate().toString();
        entity.isDay = flight.getType() == FlightType.DAY;
        entity.isBp = flight.isBp();
        entity.flightCount = flight.getFlightCount();
        entity.durationMinutes = flight.getDurationMinutes();
        entity.createdAt = createdAt;
        entity.updatedAt = updatedAt;
        return entity;
    }
}
