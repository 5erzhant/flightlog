package com.example.flightlog;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FlightSheet {
    static Map<String, String> build(List<Flight> flights, int year, boolean bpSheet,
            int generalDayMinutes, int generalNightMinutes, int generalDayFlights, int generalNightFlights) {
        int[] dayMinutes = new int[13];
        int[] nightMinutes = new int[13];
        int[] dayFlights = new int[13];
        int[] nightFlights = new int[13];
        int lastMonth = 0;
        for (Flight flight : flights) {
            // Во вкладке «Налет» учитываются все полёты; вкладка «БП» содержит только их БП-подмножество.
            if (bpSheet && !flight.isBp()) continue;
            if (flight.getDate().getYear() > year) {
                lastMonth = 12;
                continue;
            }
            // Индекс 0 хранит все записи до начала отчётного года.
            int month = flight.getDate().getYear() < year ? 0 : flight.getDate().getMonthValue();
            lastMonth = Math.max(lastMonth, month);
            if (flight.getType() == FlightType.DAY) {
                dayMinutes[month] += flight.getDurationMinutes();
                dayFlights[month] += flight.getFlightCount();
            } else {
                nightMinutes[month] += flight.getDurationMinutes();
                nightFlights[month] += flight.getFlightCount();
            }
        }

        Map<String, String> values = new HashMap<>();
        generalDayMinutes += dayMinutes[0];
        generalNightMinutes += nightMinutes[0];
        generalDayFlights += dayFlights[0];
        generalNightFlights += nightFlights[0];
        // Остаток на 1 января. В шаблоне K:L и M:N объединены.
        putExcelTime(values, "J3", generalDayMinutes + generalNightMinutes);
        putExcelTime(values, "K3", generalDayMinutes);
        putExcelTime(values, "M3", generalNightMinutes);
        values.put("O3", String.valueOf(generalDayFlights + generalNightFlights));
        values.put("P3", String.valueOf(generalDayFlights));
        values.put("Q3", String.valueOf(generalNightFlights));

        int cumulativeDayMinutes = 0, cumulativeNightMinutes = 0;
        int cumulativeDayFlights = 0, cumulativeNightFlights = 0;
        for (int month = 1; month <= lastMonth; month++) {
            int row = month + 3;
            int monthDayMinutes = dayMinutes[month];
            int monthNightMinutes = nightMinutes[month];
            int monthDayFlights = dayFlights[month];
            int monthNightFlights = nightFlights[month];
            int monthTotalMinutes = monthDayMinutes + monthNightMinutes;
            int monthTotalFlights = monthDayFlights + monthNightFlights;

            cumulativeDayMinutes += monthDayMinutes;
            cumulativeNightMinutes += monthNightMinutes;
            cumulativeDayFlights += monthDayFlights;
            cumulativeNightFlights += monthNightFlights;
            int cumulativeMinutes = cumulativeDayMinutes + cumulativeNightMinutes + generalDayMinutes + generalNightMinutes;
            int cumulativeFlights = cumulativeDayFlights + cumulativeNightFlights + generalDayFlights + generalNightFlights;

            putExcelTime(values, "B" + row, monthTotalMinutes);
            putExcelTime(values, "C" + row, monthDayMinutes);
            putExcelTime(values, "D" + row, monthNightMinutes);
            values.put("E" + row, String.valueOf(monthTotalFlights));
            values.put("F" + row, String.valueOf(monthDayFlights));
            values.put("G" + row, String.valueOf(monthNightFlights));
            putExcelTime(values, "H" + row, cumulativeDayMinutes + cumulativeNightMinutes);
            values.put("I" + row, String.valueOf(cumulativeDayFlights + cumulativeNightFlights));
            putExcelTime(values, "J" + row, cumulativeMinutes);
            putExcelTime(values, "K" + row, cumulativeDayMinutes + generalDayMinutes);
            putExcelTime(values, "M" + row, cumulativeNightMinutes + generalNightMinutes);
            values.put("O" + row, String.valueOf(cumulativeFlights));
            values.put("P" + row, String.valueOf(cumulativeDayFlights + generalDayFlights));
            values.put("Q" + row, String.valueOf(cumulativeNightFlights + generalNightFlights));
        }

        // На вкладке «БП» шаблон не содержит строки «Итого за год» (строка 17).
        // Накопительные значения БП уже записаны в месячных строках H:Q.
        if (!bpSheet) {
            putExcelTime(values, "B17", cumulativeDayMinutes + cumulativeNightMinutes);
            putExcelTime(values, "C17", cumulativeDayMinutes);
            putExcelTime(values, "D17", cumulativeNightMinutes);
            values.put("E17", String.valueOf(cumulativeDayFlights + cumulativeNightFlights));
            values.put("F17", String.valueOf(cumulativeDayFlights));
            values.put("G17", String.valueOf(cumulativeNightFlights));
        }
        return values;
    }

    private static void putExcelTime(Map<String, String> values, String cell, int totalMinutes) {
        values.put(cell, Double.toString(totalMinutes / 1440.0));
    }
}
