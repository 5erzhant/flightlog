package com.example.flightlog.ui.addflight;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.flightlog.data.repository.FlightRepository;
import com.example.flightlog.data.repository.RepositoryCallback;
import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;

import java.time.LocalDate;

/** Подготавливает данные формы полёта и сообщает экрану результат сохранения. */
public final class AddFlightViewModel extends ViewModel {
    private final FlightRepository repository;
    private final MutableLiveData<SaveState> saveState = new MutableLiveData<>();

    public AddFlightViewModel(FlightRepository repository) {
        this.repository = repository;
    }

    public LiveData<SaveState> getSaveState() {
        return saveState;
    }

    /** Сохраняет полёт с датой, выбранной пользователем. Дата обязательна. */
    public void saveFlight(LocalDate selectedDate, FlightType type, boolean bp,
                           int flightCount, int durationMinutes) {
        if (selectedDate == null) {
            saveState.setValue(SaveState.failure("Выберите дату полёта."));
            return;
        }

        final Flight flight;
        try {
            flight = new Flight(0, selectedDate, type, bp, flightCount, durationMinutes);
        } catch (IllegalArgumentException error) {
            saveState.setValue(SaveState.failure(error.getMessage()));
            return;
        }

        saveState.setValue(SaveState.saving());
        repository.addFlight(flight, new RepositoryCallback<Long>() {
            @Override
            public void onSuccess(Long id) {
                saveState.setValue(SaveState.success(id));
            }

            @Override
            public void onError(Exception error) {
                saveState.setValue(SaveState.failure("Не удалось сохранить запись."));
            }
        });
    }

    /** Изменяет существующую запись с датой, выбранной пользователем. */
    public void updateFlight(long id, LocalDate selectedDate, FlightType type, boolean bp,
                             int flightCount, int durationMinutes) {
        if (selectedDate == null) {
            saveState.setValue(SaveState.failure("Выберите дату полёта."));
            return;
        }
        final Flight flight;
        try {
            flight = new Flight(id, selectedDate, type, bp, flightCount, durationMinutes);
        } catch (IllegalArgumentException error) {
            saveState.setValue(SaveState.failure(error.getMessage()));
            return;
        }
        saveState.setValue(SaveState.saving());
        repository.updateFlight(flight, new RepositoryCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean updated) {
                saveState.setValue(updated ? SaveState.success(id)
                        : SaveState.failure("Запись уже удалена или не найдена."));
            }

            @Override
            public void onError(Exception error) {
                saveState.setValue(SaveState.failure("Не удалось изменить запись."));
            }
        });
    }

    /** Состояние операции сохранения для отображения на экране. */
    public static final class SaveState {
        public enum Status { IDLE, SAVING, SUCCESS, ERROR }

        public final Status status;
        public final Long flightId;
        public final String message;

        private SaveState(Status status, Long flightId, String message) {
            this.status = status;
            this.flightId = flightId;
            this.message = message;
        }

        public static SaveState saving() {
            return new SaveState(Status.SAVING, null, null);
        }

        public static SaveState success(long id) {
            return new SaveState(Status.SUCCESS, id, "Запись сохранена.");
        }

        public static SaveState failure(String message) {
            return new SaveState(Status.ERROR, null, message);
        }
    }
}
