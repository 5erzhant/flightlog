package com.example.flightlog.ui.addflight;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Всплывающий калькулятор для сложения нескольких промежутков времени. */
public final class FlightTimeCalculatorDialog {
    private static final int NAVY = Color.rgb(34, 52, 72);
    private static final int OUTLINE = Color.rgb(84, 105, 127);
    private final Context context;
    private final List<TimeRow> rows = new ArrayList<>();
    private LinearLayout rowsContainer;
    private TextView totalLabel;
    private AlertDialog dialog;
    private ResultListener listener;

    public FlightTimeCalculatorDialog(Context context) {
        this.context = context;
    }

    /** Открывает окно и передаёт рассчитанное время после подтверждения пользователем. */
    public void show(ResultListener resultListener) {
        listener = resultListener;
        rows.clear();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(18));
        root.setBackgroundColor(NAVY);

        ScrollView scroll = new ScrollView(context);
        rowsContainer = new LinearLayout(context);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rowsContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        Button addRow = new Button(context);
        addRow.setText("＋  Добавить время");
        outlineButton(addRow);
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, -2);
        addParams.topMargin = dp(12);
        root.addView(addRow, addParams);

        ViewGroup divider = new ViewGroup(context) {
            @Override protected void onMeasure(int width, int height) {
                setMeasuredDimension(MeasureSpec.getSize(width), dp(1));
            }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { }
        };
        divider.setBackgroundColor(OUTLINE);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
        dividerParams.topMargin = dp(18);
        root.addView(divider, dividerParams);

        TextView totalTitle = text("ИТОГО", 16, Color.LTGRAY);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(16);
        root.addView(totalTitle, titleParams);
        totalLabel = text("0 ч 00 мин", 30, Color.rgb(24, 193, 104));
        root.addView(totalLabel);

        dialog = new AlertDialog.Builder(context)
                .setTitle("Суммирование времени")
                .setView(root)
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Перенести результат", null)
                .create();
        addRow.setOnClickListener(v -> addTimeRow(0, 0));
        addTimeRow(0, 0);
        updateTotal();

        dialog.setOnShowListener(ignored -> {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(NAVY));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!validateRows()) return;
                listener.onTimeCalculated(getTotalMinutes());
                dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Color.rgb(20, 190, 100));
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.LTGRAY);
        });
        dialog.show();
    }

    private void addTimeRow(int initialHours, int initialMinutes) {
        TimeRow row = new TimeRow();
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setOrientation(LinearLayout.HORIZONTAL);
        TextView index = text("", 17, Color.LTGRAY);
        index.setGravity(Gravity.CENTER);
        line.addView(index, new LinearLayout.LayoutParams(dp(32), -2));
        row.hours = numberField(4);
        row.minutes = numberField(2);
        row.hours.setText(initialHours == 0 ? "" : String.valueOf(initialHours));
        row.minutes.setText(initialMinutes == 0 ? "" : String.valueOf(initialMinutes));
        line.addView(row.hours, new LinearLayout.LayoutParams(0, dp(56), 1));
        TextView hourUnit = text("ч", 16, Color.LTGRAY);
        hourUnit.setGravity(Gravity.CENTER);
        line.addView(hourUnit, new LinearLayout.LayoutParams(dp(28), -2));
        line.addView(row.minutes, new LinearLayout.LayoutParams(0, dp(56), 1));
        TextView minuteUnit = text("мин", 16, Color.LTGRAY);
        minuteUnit.setGravity(Gravity.CENTER);
        line.addView(minuteUnit, new LinearLayout.LayoutParams(dp(42), -2));
        Button delete = new Button(context);
        delete.setText("×");
        delete.setTextSize(26);
        delete.setTextColor(Color.rgb(245, 75, 75));
        delete.setContentDescription("Удалить строку");
        delete.setPadding(0, 0, 0, 0);
        delete.setBackgroundColor(Color.TRANSPARENT);
        line.addView(delete, new LinearLayout.LayoutParams(dp(42), dp(52)));
        row.container = line;
        row.index = index;
        rows.add(row);

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateTotal(); }
            @Override public void afterTextChanged(Editable s) { }
        };
        row.hours.addTextChangedListener(watcher);
        row.minutes.addTextChangedListener(watcher);
        delete.setOnClickListener(v -> {
            rows.remove(row);
            rowsContainer.removeView(row.container);
            if (rows.isEmpty()) addTimeRow(0, 0);
            refreshIndexes();
            updateTotal();
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        rowsContainer.addView(line, params);
        refreshIndexes();
    }

    private void refreshIndexes() {
        for (int i = 0; i < rows.size(); i++) rows.get(i).index.setText((i + 1) + ".");
    }

    private void updateTotal() {
        long total = 0;
        for (TimeRow row : rows) {
            int hours = read(row.hours);
            int minutes = read(row.minutes);
            total += (long) hours * 60 + minutes;
        }
        totalLabel.setText(String.format(Locale.getDefault(), "%d ч %02d мин", total / 60, total % 60));
    }

    private boolean validateRows() {
        for (TimeRow row : rows) {
            int hours = read(row.hours);
            int minutes = read(row.minutes);
            if (row.hours.getText().toString().trim().isEmpty()
                    && row.minutes.getText().toString().trim().isEmpty()) {
                Toast.makeText(context, "Заполните время или удалите пустую строку.", Toast.LENGTH_SHORT).show();
                return false;
            }
            if (hours == 0 && minutes == 0) {
                Toast.makeText(context, "Укажите ненулевое время.", Toast.LENGTH_SHORT).show();
                return false;
            }
            if (minutes > 59) {
                row.minutes.setError("От 0 до 59");
                row.minutes.requestFocus();
                return false;
            }
        }
        return true;
    }

    private int getTotalMinutes() {
        long result = 0;
        for (TimeRow row : rows) result += (long) read(row.hours) * 60 + read(row.minutes);
        return (int) Math.min(Integer.MAX_VALUE, result);
    }

    private int read(EditText input) {
        String value = input.getText().toString().trim();
        if (value.isEmpty()) return 0;
        try { return Integer.parseInt(value); } catch (NumberFormatException ignored) { return 0; }
    }

    private EditText numberField(int maxLength) {
        EditText field = new EditText(context);
        field.setTextColor(Color.WHITE);
        field.setGravity(Gravity.CENTER);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setSingleLine(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.TRANSPARENT);
        background.setCornerRadius(dp(30));
        background.setStroke(dp(1), OUTLINE);
        field.setBackground(background);
        return field;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void outlineButton(Button button) {
        button.setTextColor(Color.LTGRAY);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.TRANSPARENT);
        background.setCornerRadius(dp(36));
        background.setStroke(dp(1), OUTLINE);
        button.setBackground(background);
    }

    private int dp(int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class TimeRow {
        EditText hours;
        EditText minutes;
        LinearLayout container;
        TextView index;
    }

    public interface ResultListener {
        void onTimeCalculated(int totalMinutes);
    }
}
