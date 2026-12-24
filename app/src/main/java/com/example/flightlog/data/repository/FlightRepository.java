package com.example.flightlog.data.repository;

import android.os.Handler;
import android.os.Looper;

import com.example.flightlog.data.local.FlightDao;
import com.example.flightlog.data.local.FlightDatabase;
import com.example.flightlog.data.local.FlightEntity;
import com.example.flightlog.data.local.FlightMapper;
import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.util.AppLogger;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Предоставляет асинхронный доступ к полётам и скрывает Room от экранов приложения. */
public final class FlightRepository {
    private final FlightDatabase database;
    private final FlightDao flightDao;
    private final ExecutorService databaseExecutor;
    private final Handler mainThreadHandler;

    public FlightRepository(FlightDatabase database) {
        this.database = database;
        this.flightDao = database.flightDao();
        this.databaseExecutor = Executors.newSingleThreadExecutor();
        this.mainThreadHandler = new Handler(Looper.getMainLooper());
    }

    /** Сохраняет новый полёт и возвращает присвоенный базой идентификатор. */
    public void addFlight(Flight flight, RepositoryCallback<Long> callback) {
        execute(() -> database.runInTransaction(() -> {
            long now = System.currentTimeMillis();
            List<FlightEntity> matching = findSameDateAndType(flight, 0);
            if (matching.isEmpty()) {
                FlightEntity entity = FlightMapper.toEntity(flight, now, now);
                return flightDao.insert(entity);
            }

            FlightEntity combined = matching.get(0);
            combined.flightCount += flight.getFlightCount();
            combined.durationMinutes += flight.getDurationMinutes();
            combined.isBp = combined.isBp || flight.isBp();
            combined.updatedAt = now;
            if (flightDao.update(combined) == 0) {
                throw new IllegalStateException("Не удалось обновить объединённую запись полёта.");
            }
            deleteRemainingMatches(matching, combined.id);
            return combined.id;
        }), callback);
    }

    /** Обновляет полёт, сохраняя первоначальное время его создания. */
    public void updateFlight(Flight flight, RepositoryCallback<Boolean> callback) {
        execute(() -> database.runInTransaction(() -> {
            FlightEntity existing = flightDao.getById(flight.getId());
            if (existing == null) return false;
            long now = System.currentTimeMillis();
            FlightEntity updated = FlightMapper.toEntity(flight, existing.createdAt, now);
            List<FlightEntity> matching = findSameDateAndType(flight, flight.getId());
            for (FlightEntity other : matching) {
                updated.flightCount += other.flightCount;
                updated.durationMinutes += other.durationMinutes;
                updated.isBp = updated.isBp || other.isBp;
            }
            boolean saved = flightDao.update(updated) > 0;
            if (saved) deleteRemainingMatches(matching, updated.id);
            return saved;
        }), callback);
    }

    private List<FlightEntity> findSameDateAndType(Flight flight, long excludedId) {
        List<FlightEntity> matches = new ArrayList<>();
        boolean isDay = flight.getType() == com.example.flightlog.domain.model.FlightType.DAY;
        for (FlightEntity entity : flightDao.getForDate(flight.getDate().toString())) {
            if (entity.id != excludedId && entity.isDay == isDay && entity.isBp == flight.isBp()) matches.add(entity);
        }
        return matches;
    }

    private void deleteRemainingMatches(List<FlightEntity> matches, long retainedId) {
        List<Long> duplicateIds = new ArrayList<>();
        for (FlightEntity entity : matches) {
            if (entity.id != retainedId) duplicateIds.add(entity.id);
        }
        if (!duplicateIds.isEmpty()) flightDao.deleteByIds(duplicateIds);
    }

    public void deleteFlight(long id, RepositoryCallback<Boolean> callback) {
        execute(() -> flightDao.deleteById(id) > 0, callback);
    }

    /** Удаляет все записи, которые входят в одну сгруппированную строку дня. */
    public void deleteFlights(List<Long> ids, RepositoryCallback<Integer> callback) {
        if (ids == null || ids.isEmpty()) {
            mainThreadHandler.post(() -> callback.onSuccess(0));
            return;
        }
        execute(() -> flightDao.deleteByIds(ids), callback);
    }

    public void getFlight(long id, RepositoryCallback<Flight> callback) {
        execute(() -> {
            FlightEntity entity = flightDao.getById(id);
            return entity == null ? null : FlightMapper.toDomain(entity);
        }, callback);
    }

    public void getAllFlights(RepositoryCallback<List<Flight>> callback) {
        execute(() -> toDomainList(flightDao.getAll()), callback);
    }

    public void getFlightsForDate(LocalDate date, RepositoryCallback<List<Flight>> callback) {
        execute(() -> toDomainList(flightDao.getForDate(date.toString())), callback);
    }

    public void getFlightsForMonth(YearMonth month, RepositoryCallback<List<Flight>> callback) {
        execute(() -> {
            String firstDay = month.atDay(1).toString();
            String lastDay = month.atEndOfMonth().toString();
            return toDomainList(flightDao.getForDateRange(firstDay, lastDay));
        }, callback);
    }

    public void getDatesWithFlights(RepositoryCallback<List<LocalDate>> callback) {
        execute(() -> {
            List<LocalDate> dates = new ArrayList<>();
            for (String date : flightDao.getDatesWithFlights()) {
                dates.add(LocalDate.parse(date));
            }
            return dates;
        }, callback);
    }

    /** При первом чтении после обновления объединяет старые записи одного дня и типа. */
    public void consolidateDailyGroups() {
        execute(() -> database.runInTransaction(() -> {
            Map<String, FlightEntity> retainedByGroup = new HashMap<>();
            Set<String> mergedGroups = new HashSet<>();
            List<Long> duplicateIds = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (FlightEntity entity : flightDao.getAll()) {
                String key = entity.flightDate + (entity.isDay ? "|day" : "|night")
                        + (entity.isBp ? "|bp" : "|regular");
                FlightEntity retained = retainedByGroup.get(key);
                if (retained == null) {
                    retainedByGroup.put(key, entity);
                } else {
                    retained.flightCount += entity.flightCount;
                    retained.durationMinutes += entity.durationMinutes;
                    retained.isBp = retained.isBp || entity.isBp;
                    retained.updatedAt = now;
                    duplicateIds.add(entity.id);
                    mergedGroups.add(key);
                }
            }
            for (String key : mergedGroups) flightDao.update(retainedByGroup.get(key));
            if (!duplicateIds.isEmpty()) flightDao.deleteByIds(duplicateIds);
            return duplicateIds.size();
        }), new RepositoryCallback<Integer>() {
            @Override public void onSuccess(Integer ignored) { }
            @Override public void onError(Exception error) { }
        });
    }

    private List<Flight> toDomainList(List<FlightEntity> entities) {
        List<Flight> flights = new ArrayList<>(entities.size());
        for (FlightEntity entity : entities) flights.add(FlightMapper.toDomain(entity));
        return flights;
    }

    private <T> void execute(RepositoryOperation<T> operation, RepositoryCallback<T> callback) {
        databaseExecutor.execute(() -> {
            try {
                T result = operation.run();
                mainThreadHandler.post(() -> callback.onSuccess(result));
            } catch (Exception error) {
                AppLogger.error("Ошибка операции с базой полётов", error);
                mainThreadHandler.post(() -> callback.onError(error));
            }
        });
    }

    private interface RepositoryOperation<T> {
        T run() throws Exception;
    }
}
