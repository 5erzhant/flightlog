package com.example.flightlog.util;

import android.util.Log;

/** Единая точка технического логирования приложения. Не передавайте сюда данные полётов. */
public final class AppLogger {
    private static final String TAG = "FlightLog";

    private AppLogger() { }

    public static void info(String message) { Log.i(TAG, message); }
    public static void error(String message, Throwable error) { Log.e(TAG, message, error); }
}
