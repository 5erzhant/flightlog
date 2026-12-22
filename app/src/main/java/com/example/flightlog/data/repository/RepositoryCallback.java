package com.example.flightlog.data.repository;

/** Получает результат асинхронной операции репозитория в главном потоке. */
public interface RepositoryCallback<T> {
    void onSuccess(T result);
    void onError(Exception error);
}
