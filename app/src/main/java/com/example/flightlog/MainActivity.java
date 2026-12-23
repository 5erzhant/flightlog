package com.example.flightlog;

import android.content.res.ColorStateList;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.datepicker.MaterialDatePicker;

import com.example.flightlog.data.local.FlightDatabase;
import com.example.flightlog.data.repository.FlightRepository;
import com.example.flightlog.data.repository.RepositoryCallback;
import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import com.example.flightlog.ui.addflight.AddFlightViewModel;
import com.example.flightlog.ui.addflight.CustomSlider;
import com.example.flightlog.util.AppLogger;

import java.io.OutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

/** Главное меню и рабочие экраны приложения учёта налёта. */
public class MainActivity extends AppCompatActivity {
    private enum Page { HOME, FORM, CALENDAR, DAY_LIST, GENERAL, SETTINGS }
    private static final DateTimeFormatter DATE_INPUT = DateTimeFormatter
            .ofPattern("dd.MM.uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DATE_DISPLAY = DateTimeFormatter.ofPattern("dd.MM.uuuu");
    private static final String TEMPLATE_ASSET = "flight_log_template.xlsx";
    private static final String XLSX_MIME_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String SPREADSHEET_NS =
            "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final DateTimeFormatter DATE_LONG_RU = DateTimeFormatter
            .ofPattern("d MMMM uuuu 'года'", new Locale("ru"));
    private static final String[] MONTH_NAMES = {
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    };
    private FlightRepository repository;
    private AddFlightViewModel viewModel;
    private LinearLayout content;
    private YearMonth shownMonth = YearMonth.now();
    private LocalDate selectedDate;
    private View calendarMonthArea;
    private ActivityResultLauncher<Intent> folderPicker;
    private Page currentPage = Page.HOME;
    private Page formReturnPage = Page.HOME;
    private LocalDate formReturnDate;
    private ImageButton themeButton;
    private Button formSaveButton;
    private boolean formHasUnsavedChanges;
    private boolean saveInProgress;
    private boolean formIsEditing;
    private LocalDate currentFormDate;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        repository = new FlightRepository(FlightDatabase.getInstance(getApplicationContext()));
        repository.consolidateDailyGroups();
        viewModel = new ViewModelProvider(this, new AddFlightViewModelFactory(repository))
                .get(AddFlightViewModel.class);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { navigateBack(); }
        });
        folderPicker = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                Uri uri = result.getData().getData();
                if (uri != null) {
                    int grantedFlags = result.getData().getFlags()
                            & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    try {
                        getContentResolver().takePersistableUriPermission(uri, grantedFlags);
                        getPreferences(MODE_PRIVATE).edit().putString("export_folder", uri.toString()).apply();
                        if (currentPage == Page.SETTINGS) showSettings();
                        showMessage("Папка таблицы сохранена.");
                    } catch (Exception error) {
                        AppLogger.error("Не удалось сохранить доступ к папке таблицы", error);
                        showMessage("Не удалось сохранить доступ к папке. Выберите другую папку.");
                    }
                }
            }
        });
        viewModel.getSaveState().observe(this, result -> {
            if (result == null) return;
            if (result.status == AddFlightViewModel.SaveState.Status.SAVING) {
                saveInProgress = true;
                if (formSaveButton != null) formSaveButton.setEnabled(false);
            } else if (result.status == AddFlightViewModel.SaveState.Status.SUCCESS) {
                saveInProgress = false;
                formHasUnsavedChanges = false;
                showMessage(result.message);
                if (currentPage == Page.FORM && !formIsEditing) {
                    Page returnPage = formReturnPage;
                    LocalDate returnDate = formReturnDate;
                    LocalDate savedDate = currentFormDate;
                    showFlightForm(null, savedDate != null ? savedDate :
                            (returnPage == Page.DAY_LIST ? returnDate : null));
                    formReturnPage = returnPage;
                    formReturnDate = returnDate;
                } else if (formSaveButton != null) {
                    formSaveButton.setEnabled(true);
                }
            } else if (result.status == AddFlightViewModel.SaveState.Status.ERROR) {
                saveInProgress = false;
                if (formSaveButton != null) formSaveButton.setEnabled(true);
                showMessage(result.message);
            }
        });
        showHome();
    }

    private void showHome() {
        currentPage = Page.HOME;
        screen("Учёт налёта");
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.removeViewAt(0);

        boolean dark = isFormDark();
        TextView title = label("Учёт налёта");
        title.setTextSize(26);
        title.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        title.setGravity(Gravity.CENTER);
        content.addView(title, new LinearLayout.LayoutParams(-1, dp(54)));

        themeButton = createThemeButton(dark);
        ViewGroup appWindow = findViewById(android.R.id.content);
        FrameLayout.LayoutParams themeButtonParams = new FrameLayout.LayoutParams(dp(54), dp(54),
                Gravity.TOP | Gravity.END);
        themeButtonParams.topMargin = dp(56);
        themeButtonParams.rightMargin = dp(4);
        appWindow.addView(themeButton, themeButtonParams);

        styleHomeMenuButton(menu("Добавить", () -> showFlightForm(null, null)), dark);
        styleHomeMenuButton(menu("Редактировать", this::showCalendar), dark);
        styleHomeMenuButton(menu("Настройки", this::showSettings), dark);
        applyHomeTheme(dark);
        themeButton.setOnClickListener(v -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("dark_form", !isFormDark()).apply();
            showHome();
        });
    }

    private ImageButton createThemeButton(boolean dark) {
        ImageButton toggle = new ImageButton(this);
        toggle.setImageResource(dark ? R.drawable.ic_night_moon : R.drawable.ic_day_sun);
        toggle.setContentDescription(dark ? "Ночной режим" : "Дневной режим");
        toggle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        toggle.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable circle = new GradientDrawable();
        circle.setColor(dark ? Color.rgb(21, 48, 73) : Color.rgb(57, 134, 194));
        circle.setShape(GradientDrawable.OVAL);
        circle.setStroke(dp(2), Color.rgb(86, 164, 222));
        toggle.setBackground(circle);
        return toggle;
    }

    private void styleHomeMenuButton(Button button, boolean dark) {
        button.setTextSize(20);
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        button.setMinHeight(dp(58));
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(13, 35, 59) : Color.rgb(249, 251, 253));
        background.setCornerRadius(dp(18));
        background.setStroke(dp(1), dark ? Color.rgb(53, 105, 151) : Color.rgb(145, 169, 191));
        button.setBackground(background);
    }

    private void applyHomeTheme(boolean dark) {
        int background = dark ? Color.rgb(5, 19, 36) : Color.rgb(235, 241, 247);
        content.setBackgroundColor(background);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
    }

    private void showFlightForm(Flight flight, LocalDate presetDate) {
        formHasUnsavedChanges = false;
        saveInProgress = false;
        formSaveButton = null;
        formIsEditing = flight != null;
        formReturnPage = currentPage;
        formReturnDate = currentPage == Page.DAY_LIST ? selectedDate : null;
        currentPage = Page.FORM;
        screen(flight == null ? "Добавить полёт" : "Редактировать полёт");
        content.setBackgroundColor(Color.rgb(5, 19, 36));
        getWindow().setStatusBarColor(Color.rgb(5, 19, 36));
        getWindow().setNavigationBarColor(Color.rgb(5, 19, 36));
        final LocalDate[] chosenDate = {flight != null ? flight.getDate()
                : presetDate != null ? presetDate : LocalDate.now()};
        currentFormDate = chosenDate[0];

        content.removeViewAt(0);
        LinearLayout topBar = row();
        Button title = button("Новая запись");
        title.setTextSize(26); title.setTextColor(Color.WHITE); title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setBackgroundColor(Color.TRANSPARENT);
        topBar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(topBar);

        Button chooseDate = button("▣  Календарь");
        chooseDate.setText(enlargeLeadingIcon("▣  Календарь", 1.3f));
        chooseDate.setTextSize(20);
        chooseDate.setTextColor(Color.WHITE);
        chooseDate.setTag("preserve-form-background");
        GradientDrawable dateBackground = new GradientDrawable();
        dateBackground.setColor(Color.TRANSPARENT);
        dateBackground.setCornerRadius(dp(12));
        dateBackground.setStroke(dp(1), Color.rgb(69, 111, 149));
        chooseDate.setBackground(dateBackground);
        LinearLayout.LayoutParams dateParams = (LinearLayout.LayoutParams) chooseDate.getLayoutParams();
        dateParams.bottomMargin = dp(8);
        content.addView(chooseDate, dateParams);

        CustomSlider yearBar = new CustomSlider(this), monthBar = new CustomSlider(this), dayBar = new CustomSlider(this);
        yearBar.setRange(2016, 2036, 1);
        monthBar.setRange(1, 12, 1);
        dayBar.setRange(1, 31, 1);
        yearBar.setLabel("Год");
        monthBar.setLabel("Месяц");
        dayBar.setLabel("Число");
        yearBar.setValueFormatter(String::valueOf);
        monthBar.setValueFormatter(this::monthName);
        dayBar.setValueFormatter(String::valueOf);
        TextView yearValue = sliderCard("▢  Год", "—", yearBar, "2016", "2036");
        TextView monthValue = sliderCard("▦  Месяц", "—", monthBar, "1", "12");
        TextView dayValue = sliderCard("▣  Число", "—", dayBar, "1", "31");
        setDateSliderState(yearBar, monthBar, dayBar, yearValue, monthValue, dayValue, chosenDate[0]);
        chooseDate.setOnClickListener(v -> {
            long firstAllowedDate = LocalDate.of(2016, 1, 1).toEpochDay() * 86_400_000L;
            long lastAllowedDate = LocalDate.of(2036, 12, 31).toEpochDay() * 86_400_000L;
            com.google.android.material.datepicker.CalendarConstraints constraints =
                    new com.google.android.material.datepicker.CalendarConstraints.Builder()
                            .setStart(firstAllowedDate).setEnd(lastAllowedDate).build();
            MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                    .setTheme(isFormDark() ? R.style.ThemeOverlay_Flightlog_DatePicker_Dark
                            : R.style.ThemeOverlay_Flightlog_DatePicker_Light)
                    .setCalendarConstraints(constraints)
                    .setSelection(chosenDate[0].toEpochDay() * 86_400_000L)
                    .setTitleText("Выберите дату полёта").build();
            picker.addOnPositiveButtonClickListener(selection -> {
                LocalDate newDate = LocalDate.ofEpochDay(selection / 86_400_000L);
                if (!newDate.equals(chosenDate[0])) formHasUnsavedChanges = true;
                chosenDate[0] = newDate;
                currentFormDate = newDate;
                setDateSliderState(yearBar, monthBar, dayBar, yearValue, monthValue, dayValue, chosenDate[0]);
            });
            picker.show(getSupportFragmentManager(), "flight_date_picker");
        });
        CustomSlider.OnValueChangeListener dateListener = (slider, value, fromUser) -> {
            if (!fromUser || chosenDate[0] == null) return;
            int year = yearBar.getValue();
            int month = monthBar.getValue();
            int maxDay = java.time.YearMonth.of(year, month).lengthOfMonth();
            dayBar.setRange(1, maxDay, 1);
            int day = Math.min(dayBar.getValue(), maxDay);
            dayBar.setValue(day);
            chosenDate[0] = LocalDate.of(year, month, day);
            currentFormDate = chosenDate[0];
            updateSliderValueLabels(yearValue, monthValue, dayValue, chosenDate[0]);
            formHasUnsavedChanges = true;
        };
        yearBar.setOnValueChangeListener(dateListener);
        monthBar.setOnValueChangeListener(dateListener);
        dayBar.setOnValueChangeListener(dateListener);

        CustomSlider countBar = new CustomSlider(this);
        int maxFlightCount = Math.max(20, flight == null ? 20 : flight.getFlightCount());
        countBar.setRange(1, maxFlightCount, 1);
        countBar.setValue(flight == null ? 1 : flight.getFlightCount());
        TextView countValue = sliderCard("✈  Количество полётов", String.valueOf(countBar.getValue()),
                countBar, "1", String.valueOf(maxFlightCount));
        countValue.setText(String.valueOf(countBar.getValue()));
        countBar.setLabel("Количество полётов");
        countBar.setValueFormatter(value -> String.valueOf(value));
        countBar.setOnValueChangeListener((slider, value, fromUser) -> {
            animateValueChange(countValue, String.valueOf(value));
            if (fromUser) formHasUnsavedChanges = true;
        });
        CustomSlider hoursBar = new CustomSlider(this);
        int maxHours = Math.max(10, flight == null ? 10 : flight.getDurationMinutes() / 60);
        hoursBar.setRange(0, maxHours, 1);
        CustomSlider minutesBar = new CustomSlider(this); minutesBar.setRange(0, 59, 1);
        if (flight != null) {
            hoursBar.setValue(flight.getDurationMinutes() / 60);
            minutesBar.setValue(flight.getDurationMinutes() % 60);
        }
        TextView durationHeading = label("Продолжительность");
        durationHeading.setTextColor(Color.WHITE);
        durationHeading.setTextSize(20);
        durationHeading.setGravity(Gravity.CENTER);
        durationHeading.setPadding(0, 0, 0, dp(8));
        durationHeading.setBackgroundColor(Color.TRANSPARENT);
        content.addView(durationHeading, new LinearLayout.LayoutParams(-1, -2));
        TextView hoursValue = adjustableSliderCard("◷  Часы", hoursBar.getValue() + " ч", hoursBar,
                "0", String.valueOf(maxHours), 1, " ч");
        TextView minutesValue = adjustableSliderCard("◴  Минуты", minutesBar.getValue() + " мин", minutesBar,
                "0", "59", 1, " мин");
        hoursBar.setLabel("Часы");
        hoursBar.setValueFormatter(value -> value + " ч");
        minutesBar.setLabel("Минуты");
        minutesBar.setValueFormatter(value -> value + " мин");
        hoursBar.setOnValueChangeListener((slider, value, fromUser) -> {
            animateValueChange(hoursValue, value + " ч");
            if (fromUser) formHasUnsavedChanges = true;
        });
        minutesBar.setOnValueChangeListener((slider, value, fromUser) -> {
            animateValueChange(minutesValue, value + " мин");
            if (fromUser) formHasUnsavedChanges = true;
        });

        LinearLayout typeCard = formCard();
        LinearLayout typeRow = row();
        typeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout typeTitle = row();
        typeTitle.setGravity(Gravity.CENTER_VERTICAL);
        TextView typeIcon = new TextView(this);
        typeIcon.setText("☼");
        typeIcon.setTextColor(Color.rgb(255, 211, 64));
        typeIcon.setTag("day-night-symbol");
        typeIcon.setTextSize(26);
        LinearLayout.LayoutParams typeIconParams = new LinearLayout.LayoutParams(dp(32), -2);
        typeIconParams.rightMargin = dp(3);
        typeTitle.addView(typeIcon, typeIconParams);
        LinearLayout typeWords = new LinearLayout(this);
        typeWords.setOrientation(LinearLayout.VERTICAL);
        typeWords.setGravity(Gravity.CENTER_VERTICAL);
        TextView timeWord = new TextView(this);
        timeWord.setText("Время");
        TextView dayPartWord = new TextView(this);
        dayPartWord.setText("суток");
        for (TextView word : new TextView[]{timeWord, dayPartWord}) {
            word.setTextColor(Color.WHITE);
            word.setTextSize(18);
            word.setIncludeFontPadding(false);
            typeWords.addView(word, new LinearLayout.LayoutParams(-2, -2));
        }
        typeTitle.addView(typeWords);
        typeRow.addView(typeTitle, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout typeChoices = new FrameLayout(this);
        typeChoices.setTag("day-night-track");
        TextView dayChoice = segmentLabel("День");
        TextView nightChoice = segmentLabel("Ночь");
        typeChoices.addView(dayChoice, new FrameLayout.LayoutParams(dp(106), -1,
                Gravity.START | Gravity.TOP));
        FrameLayout.LayoutParams nightLabelParams = new FrameLayout.LayoutParams(dp(106), -1,
                Gravity.START | Gravity.TOP);
        nightLabelParams.leftMargin = dp(106);
        typeChoices.addView(nightChoice, nightLabelParams);

        FrameLayout selectedThumb = new FrameLayout(this);
        GradientDrawable selectedThumbBackground = new GradientDrawable();
        selectedThumbBackground.setColor(Color.rgb(0, 130, 235));
        selectedThumbBackground.setCornerRadius(dp(24));
        selectedThumbBackground.setStroke(dp(1), Color.rgb(67, 181, 255));
        selectedThumb.setBackground(selectedThumbBackground);
        TextView selectedLabel = new TextView(this);
        selectedLabel.setGravity(Gravity.CENTER);
        selectedLabel.setTextColor(Color.WHITE);
        selectedLabel.setTextSize(16);
        selectedLabel.setTag("day-night-option");
        selectedThumb.addView(selectedLabel, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        typeChoices.addView(selectedThumb, new FrameLayout.LayoutParams(dp(106), dp(42),
                Gravity.START | Gravity.CENTER_VERTICAL));
        typeRow.addView(typeChoices, new LinearLayout.LayoutParams(dp(212), dp(44)));
        typeCard.addView(typeRow); content.addView(typeCard);
        final FlightType[] selectedType = {flight != null ? flight.getType() : FlightType.DAY};
        Runnable updateTypeButtons = () -> {
            boolean day = selectedType[0] == FlightType.DAY;
            selectedLabel.setText(timeOfDayOption(day));
            float target = day ? 0f : dp(106);
            selectedThumb.animate().cancel();
            selectedThumb.animate().translationX(target).setDuration(150).start();
        };
        dayChoice.setOnClickListener(v -> {
            if (selectedType[0] != FlightType.DAY) formHasUnsavedChanges = true;
            selectedType[0] = FlightType.DAY; updateTypeButtons.run();
        });
        nightChoice.setOnClickListener(v -> {
            if (selectedType[0] != FlightType.NIGHT) formHasUnsavedChanges = true;
            selectedType[0] = FlightType.NIGHT; updateTypeButtons.run();
        });
        selectedThumb.setOnClickListener(v -> {
            formHasUnsavedChanges = true;
            selectedType[0] = selectedType[0] == FlightType.DAY ? FlightType.NIGHT : FlightType.DAY;
            updateTypeButtons.run();
        });
        selectedLabel.setOnClickListener(v -> selectedThumb.performClick());
        updateTypeButtons.run();

        LinearLayout bpCard = formCard();
        Switch bp = new Switch(this);
        bp.setText(enlargeLeadingIcon("⊙  Боевое применение", 1.3f));
        bp.setTextSize(20);
        bp.setTag("bp-switch");
        bp.setChecked(flight != null && flight.isBp());
        styleBpSwitch(bp, isFormDark());
        bp.setOnCheckedChangeListener((buttonView, isChecked) -> formHasUnsavedChanges = true);
        bpCard.addView(bp); content.addView(bpCard);

        Button save = button("Сохранить");
        save.setTextSize(22);
        save.setGravity(Gravity.CENTER);
        save.setTextColor(Color.WHITE);
        save.setTag("save-button");
        save.setMinHeight(dp(62));
        save.setPadding(dp(16), 0, dp(16), 0);
        save.setStateListAnimator(null);
        save.setElevation(0f);
        GradientDrawable saveBackground = new GradientDrawable();
        saveBackground.setColor(Color.rgb(20, 150, 65));
        saveBackground.setCornerRadius(dp(40));
        saveBackground.setStroke(dp(1), Color.rgb(67, 220, 112));
        save.setBackground(saveBackground);
        FrameLayout saveContainer = new FrameLayout(this);
        saveContainer.setClipChildren(false);
        saveContainer.addView(save, new FrameLayout.LayoutParams(-1, -1));
        ImageView saveIcon = new ImageView(this);
        saveIcon.setImageResource(R.drawable.save_floppy_user);
        saveIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        saveIcon.setElevation(dp(2));
        FrameLayout.LayoutParams saveIconParams = new FrameLayout.LayoutParams(dp(28), dp(28),
                Gravity.TOP | Gravity.START);
        saveContainer.addView(saveIcon, saveIconParams);
        saveContainer.addOnLayoutChangeListener((view, left, top, right, bottom,
                                                  oldLeft, oldTop, oldRight, oldBottom) -> {
            int iconLeft = Math.round((right - left - save.getPaint().measureText(
                    save.getText().toString())) / 2f - dp(28) - dp(8));
            int iconTop = (bottom - top - dp(28)) / 2;
            FrameLayout.LayoutParams iconLayout = (FrameLayout.LayoutParams) saveIcon.getLayoutParams();
            if (iconLayout.leftMargin != iconLeft || iconLayout.topMargin != iconTop) {
                iconLayout.leftMargin = iconLeft;
                iconLayout.topMargin = iconTop;
                saveIcon.setLayoutParams(iconLayout);
            }
        });
        LinearLayout.LayoutParams saveContainerParams = new LinearLayout.LayoutParams(-1, dp(62));
        saveContainerParams.topMargin = dp(5);
        content.addView(saveContainer, saveContainerParams);
        formSaveButton = save;
        save.setOnClickListener(v -> {
            if (chosenDate[0] == null) { showMessage("Сначала выберите дату полёта."); return; }
            int flightCount = countBar.getValue();
            int duration = hoursBar.getValue() * 60 + minutesBar.getValue();
            if (duration <= 0) {
                showFlightValidationDialog();
                return;
            }
            if (flight == null && !formHasUnsavedChanges) {
                showMessage("Измените данные перед созданием следующей записи.");
                return;
            }
            if (flight == null) viewModel.saveFlight(chosenDate[0], selectedType[0], bp.isChecked(), flightCount, duration);
            else viewModel.updateFlight(flight.getId(), chosenDate[0], selectedType[0], bp.isChecked(), flightCount, duration);
        });

        Button calculator = button("▤  Калькулятор времени");
        calculator.setText(enlargeLeadingIcon("▤  Калькулятор времени", 1.3f));
        calculator.setTextSize(20);
        calculator.setMinHeight(dp(62));
        calculator.setPadding(dp(16), 0, dp(16), 0);
        calculator.setTag("calculator-button");
        GradientDrawable calculatorBackground = new GradientDrawable();
        calculatorBackground.setColor(Color.rgb(13, 35, 59));
        calculatorBackground.setCornerRadius(dp(18));
        calculatorBackground.setStroke(dp(2), Color.rgb(80, 190, 255));
        calculator.setBackground(calculatorBackground);
        // Кнопка калькулятора располагается после сохранения, как в макете.
        content.addView(calculator);
        calculator.setOnClickListener(v -> new com.example.flightlog.ui.addflight.FlightTimeCalculatorDialog(this)
                .show(totalMinutes -> {
                    int totalHours = totalMinutes / 60;
                    hoursBar.setRange(0, Math.max(10, totalHours), 1);
                    hoursBar.setValue(totalHours);
                    minutesBar.setValue(totalMinutes % 60);
                    hoursValue.setText(totalHours + " ч");
                    minutesValue.setText((totalMinutes % 60) + " мин");
                    formHasUnsavedChanges = true;
                }));
        View bottomSpacer = new View(this);
        content.addView(bottomSpacer, new LinearLayout.LayoutParams(1, dp(36)));
        applyFormTheme(content, isFormDark());
        updateTypeButtons.run();
    }

    private TextView sliderCard(String title, String value, CustomSlider slider, String minimum, String maximum) {
        LinearLayout card = formCard();
        LinearLayout heading = row();
        TextView name = formHeadingLabel(title);
        TextView amount = valuePill(value);
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.leftMargin = dp(8);
        heading.addView(amount, valueParams);
        card.addView(heading);
        addCustomSlider(card, slider);
        content.addView(card);
        return amount;
    }

    private TextView adjustableSliderCard(String title, String value, CustomSlider slider,
                                          String minimum, String maximum, int step, String unit) {
        LinearLayout card = formCard();
        LinearLayout heading = row();
        TextView name = formHeadingLabel(title);
        TextView amount = valuePill(value);
        Button minus = button("−"), plus = button("+");
        styleStepButton(minus, isFormDark()); styleStepButton(plus, isFormDark());
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(minus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        heading.addView(amount, new LinearLayout.LayoutParams(dp(116), -2));
        heading.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(heading);
        addCustomSlider(card, slider);
        minus.setOnClickListener(v -> slider.setValueFromUser(Math.max(slider.getMinimum(), slider.getValue() - step)));
        plus.setOnClickListener(v -> slider.setValueFromUser(Math.min(slider.getMaximum(), slider.getValue() + step)));
        content.addView(card);
        return amount;
    }

    private void addCustomSlider(LinearLayout card, CustomSlider slider) {
        slider.setPalette(isFormDark());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(44));
        card.addView(slider, params);
    }

    private TextView valuePill(String value) {
        TextView amount = label(value);
        amount.setTextColor(Color.WHITE);
        amount.setTextSize(18);
        amount.setGravity(Gravity.CENTER);
        amount.setPadding(dp(12), dp(2), dp(12), dp(2));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.rgb(20, 45, 68));
        pill.setCornerRadius(dp(24));
        pill.setStroke(dp(1), Color.rgb(69, 111, 149));
        amount.setBackground(pill);
        return amount;
    }

    private TextView formHeadingLabel(String text) {
        TextView heading = label(text);
        heading.setText(enlargeLeadingIcon(text, 1.3f));
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(20);
        return heading;
    }

    private CharSequence enlargeLeadingIcon(String text, float scale) {
        int separator = text.indexOf("  ");
        if (separator <= 0) separator = text.indexOf(' ');
        if (separator <= 0) return text;
        SpannableString styled = new SpannableString(text);
        styled.setSpan(new RelativeSizeSpan(scale), 0, separator, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    private TextView segmentLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(Color.WHITE);
        label.setTextSize(16);
        label.setGravity(Gravity.CENTER);
        label.setClickable(true);
        return label;
    }

    private CharSequence timeOfDayOption(boolean day) {
        String text = day ? "☀  День" : "☾  Ночь";
        SpannableString styled = new SpannableString(text);
        styled.setSpan(new RelativeSizeSpan(1.3f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        styled.setSpan(new ForegroundColorSpan(day ? Color.rgb(255, 211, 64) : Color.WHITE),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    private void styleDayNightTrack(FrameLayout track, boolean dark) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(18, 40, 61) : Color.rgb(225, 235, 244));
        background.setCornerRadius(dp(24));
        background.setStroke(dp(1), dark ? Color.rgb(72, 103, 133) : Color.rgb(137, 161, 182));
        track.setBackground(background);
    }

    private void styleStepButton(Button button, boolean dark) {
        button.setTag("step-button");
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        button.setTextSize(18);
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(0, 0, 0, 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(20, 45, 68) : Color.rgb(225, 235, 244));
        background.setCornerRadius(dp(17));
        background.setStroke(dp(1), dark ? Color.rgb(69, 111, 149) : Color.rgb(137, 161, 182));
        button.setBackground(new InsetDrawable(background, dp(7), dp(7), dp(7), dp(7)));
    }

    private LinearLayout formCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.rgb(13, 35, 59));
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), Color.rgb(53, 105, 151));
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        card.setLayoutParams(params);
        return card;
    }

    private void setDateSliderState(CustomSlider year, CustomSlider month, CustomSlider day,
                                    TextView yearText, TextView monthText, TextView dayText, LocalDate date) {
        year.setRange(2016, 2036, 1);
        month.setRange(1, 12, 1);
        day.setRange(1, java.time.YearMonth.of(date.getYear(), date.getMonthValue()).lengthOfMonth(), 1);
        year.setValue(date.getYear());
        month.setValue(date.getMonthValue());
        day.setValue(date.getDayOfMonth());
        updateSliderValueLabels(yearText, monthText, dayText, date);
    }

    private void updateSliderValueLabels(TextView yearText, TextView monthText, TextView dayText, LocalDate date) {
        animateValueChange(yearText, String.valueOf(date.getYear()));
        animateValueChange(monthText, monthName(date.getMonthValue()));
        animateValueChange(dayText, String.valueOf(date.getDayOfMonth()));
    }

    private void animateValueChange(TextView view, String nextValue) {
        if (nextValue.contentEquals(view.getText())) return;
        view.animate().cancel();
        view.setText(nextValue);
        view.setScaleX(0.94f);
        view.setScaleY(0.94f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
    }

    private String monthName(int month) {
        return MONTH_NAMES[month - 1];
    }

    private boolean isFormDark() {
        return getPreferences(MODE_PRIVATE).getBoolean("dark_form", true);
    }

    private void applyFormTheme(View view, boolean dark) {
        int foreground = dark ? Color.WHITE : Color.rgb(20, 38, 58);
        if (view == content) {
            view.setBackgroundColor(dark ? Color.rgb(5, 19, 36) : Color.rgb(235, 241, 247));
            getWindow().setStatusBarColor(dark ? Color.rgb(5, 19, 36) : Color.rgb(235, 241, 247));
            getWindow().setNavigationBarColor(dark ? Color.rgb(5, 19, 36) : Color.rgb(235, 241, 247));
        } else if (view instanceof LinearLayout && view.getBackground() instanceof GradientDrawable) {
            GradientDrawable card = new GradientDrawable();
            card.setColor(dark ? Color.rgb(13, 35, 59) : Color.rgb(249, 251, 253));
            card.setCornerRadius(dp(16));
            card.setStroke(dp(1), dark ? Color.rgb(53, 105, 151) : Color.rgb(145, 169, 191));
            view.setBackground(card);
        }
        if (view instanceof FrameLayout && "day-night-track".equals(view.getTag())) {
            styleDayNightTrack((FrameLayout) view, dark);
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if ("step-button".equals(text.getTag())) styleStepButton((Button) text, dark);
            else if ("calculator-button".equals(text.getTag())) styleCalculatorButton((Button) text, dark);
            else if ("bp-switch".equals(text.getTag())) styleBpSwitch((Switch) text, dark);
            else if ("day-night-option".equals(text.getTag())) text.setTextColor(Color.WHITE);
            else if ("day-night-symbol".equals(text.getTag())) text.setTextColor(Color.rgb(255, 211, 64));
            else if ("save-button".equals(text.getTag())) text.setTextColor(Color.WHITE);
            else text.setTextColor(foreground);
            if (!"preserve-form-background".equals(text.getTag())
                    && !"save-button".equals(text.getTag())
                    && !"step-button".equals(text.getTag())
                    && !"calculator-button".equals(text.getTag())
                    && !"bp-switch".equals(text.getTag())
                    && !"day-night-option".equals(text.getTag())
                    && text.getBackground() instanceof GradientDrawable) {
                GradientDrawable background = new GradientDrawable();
                background.setColor(dark ? Color.rgb(20, 45, 68) : Color.rgb(225, 235, 244));
                background.setCornerRadius(dp(24));
                background.setStroke(dp(1), dark ? Color.rgb(69, 111, 149) : Color.rgb(137, 161, 182));
                text.setBackground(background);
            }
        }
        if (view instanceof CustomSlider) ((CustomSlider) view).setPalette(dark);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) applyFormTheme(group.getChildAt(i), dark);
        }
    }

    private void styleCalculatorButton(Button button, boolean dark) {
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(13, 35, 59) : Color.rgb(232, 241, 249));
        background.setCornerRadius(dp(18));
        background.setStroke(dp(2), dark ? Color.rgb(80, 190, 255) : Color.rgb(0, 130, 220));
        button.setBackground(background);
    }

    private void styleBpSwitch(Switch toggle, boolean dark) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int[] thumbColors = new int[]{
                Color.rgb(0, 143, 255),
                dark ? Color.rgb(205, 221, 235) : Color.rgb(72, 96, 116)
        };
        int[] trackColors = new int[]{
                dark ? Color.rgb(20, 130, 205) : Color.rgb(83, 171, 224),
                dark ? Color.rgb(62, 82, 102) : Color.rgb(165, 184, 201)
        };
        toggle.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        toggle.setThumbTintList(new ColorStateList(states, thumbColors));
        toggle.setTrackTintList(new ColorStateList(states, trackColors));
    }

    private void navigateBack() {
        if (currentPage == Page.FORM) {
            requestLeaveFlightForm();
        } else if (currentPage == Page.DAY_LIST) {
            showCalendar();
        } else if (currentPage == Page.GENERAL) {
            showSettings();
        } else {
            showHome();
        }
    }

    private void requestLeaveFlightForm() {
        if (saveInProgress) {
            showMessage("Запись сохраняется. Подождите завершения сохранения.");
            return;
        }
        if (!formHasUnsavedChanges) {
            leaveFlightForm();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Сохранить запись?")
                .setMessage("Введённые данные ещё не сохранены. Сохранить запись перед выходом?")
                .setPositiveButton("Да", (dialog, which) -> {
                    if (formSaveButton != null) formSaveButton.performClick();
                })
                .setNegativeButton("Нет", (dialog, which) -> {
                    formHasUnsavedChanges = false;
                    leaveFlightForm();
                })
                .show();
    }

    private void leaveFlightForm() {
        formSaveButton = null;
        formHasUnsavedChanges = false;
        if (formReturnPage == Page.DAY_LIST && formReturnDate != null) {
            showFlightsForDate(formReturnDate);
        } else {
            showHome();
        }
    }

    private void showFlightValidationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Проверьте данные")
                .setMessage("Укажите продолжительность полёта перед сохранением.")
                .setPositiveButton("Хорошо", null)
                .show();
    }

    private void showCalendar() {
        currentPage = Page.CALENDAR;
        screen("Полёты по календарю");
        content.removeViewAt(0);
        content.setGravity(Gravity.TOP);
        boolean dark = isFormDark();
        content.addView(new View(this), new LinearLayout.LayoutParams(1, dp(30)));

        LinearLayout calendarBody = new LinearLayout(this);
        calendarBody.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nav = row();
        nav.setGravity(Gravity.CENTER_VERTICAL);
        Button previous = button("‹");
        Button next = button("›");
        TextView monthTitle = label(monthName(shownMonth.getMonthValue()) + " " + shownMonth.getYear());
        monthTitle.setGravity(Gravity.CENTER);
        monthTitle.setTextSize(20);
        monthTitle.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        styleCalendarNavigationButton(previous, dark);
        styleCalendarNavigationButton(next, dark);
        LinearLayout.LayoutParams previousParams = new LinearLayout.LayoutParams(dp(54), dp(48));
        previousParams.setMargins(dp(2), dp(4), dp(2), dp(4));
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(dp(54), dp(48));
        nextParams.setMargins(dp(2), dp(4), dp(2), dp(4));
        nav.addView(previous, previousParams);
        nav.addView(monthTitle, new LinearLayout.LayoutParams(0, -2, 1));
        nav.addView(next, nextParams);
        calendarBody.addView(nav);
        previous.setOnClickListener(v -> { shownMonth = shownMonth.minusMonths(1); showCalendar(); });
        next.setOnClickListener(v -> { shownMonth = shownMonth.plusMonths(1); showCalendar(); });
        LinearLayout calendarGrid = new LinearLayout(this);
        calendarGrid.setOrientation(LinearLayout.VERTICAL);
        calendarBody.addView(calendarGrid);
        CalendarMonthSwipeFrame swipeArea = new CalendarMonthSwipeFrame(this);
        swipeArea.addView(calendarBody, new FrameLayout.LayoutParams(-1, -2));
        content.addView(swipeArea, new LinearLayout.LayoutParams(-1, -2));
        calendarMonthArea = swipeArea;
        applyHomeTheme(dark);
        repository.getDatesWithFlights(new RepositoryCallback<List<LocalDate>>() {
            @Override public void onSuccess(List<LocalDate> dates) {
                drawCalendarGrid(dates, calendarGrid);
            }
            @Override public void onError(Exception error) { showMessage("Не удалось загрузить календарь."); }
        });
    }

    private void styleCalendarNavigationButton(Button button, boolean dark) {
        button.setTextSize(24);
        button.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(13, 35, 59) : Color.rgb(249, 251, 253));
        background.setCornerRadius(dp(14));
        background.setStroke(dp(1), dark ? Color.rgb(53, 105, 151) : Color.rgb(145, 169, 191));
        button.setBackground(background);
    }

    /** Перелистывает отображаемый месяц жестом влево или вправо по календарю. */
    private final class CalendarMonthSwipeFrame extends FrameLayout {
        private float startX;
        private float startY;
        private boolean monthSwipe;
        private boolean allowMonthSwipe;

        CalendarMonthSwipeFrame(android.content.Context context) { super(context); }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                startX = event.getX();
                startY = event.getY();
                monthSwipe = false;
                allowMonthSwipe = startX > dp(48) && startX < getWidth() - dp(48);
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - startX;
                float dy = event.getY() - startY;
                monthSwipe = allowMonthSwipe && Math.abs(dx) >= dp(56)
                        && Math.abs(dx) > Math.abs(dy) * 1.25f;
                return monthSwipe;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                if (monthSwipe) {
                    float dx = event.getX() - startX;
                    shownMonth = dx < 0 ? shownMonth.plusMonths(1) : shownMonth.minusMonths(1);
                    showCalendar();
                }
                monthSwipe = false;
                return true;
            }
            return monthSwipe || super.onTouchEvent(event);
        }
    }

    private void drawCalendarGrid(List<LocalDate> dates, LinearLayout calendarGrid) {
        if (!isFinishing() && content != null && calendarGrid.isAttachedToWindow()) {
            boolean dark = isFormDark();
            String[] weekdays = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
            LinearLayout week = row();
            for (String name : weekdays) {
                TextView dayName = label(name);
                dayName.setGravity(Gravity.CENTER);
                dayName.setTextColor(dark ? Color.rgb(190, 213, 232) : Color.rgb(62, 82, 101));
                dayName.setTextSize(14);
                week.addView(dayName, new LinearLayout.LayoutParams(0, dp(38), 1));
            }
            calendarGrid.addView(week);
            int offset = shownMonth.atDay(1).getDayOfWeek().getValue() - 1;
            int days = shownMonth.lengthOfMonth();
            for (int day = 0; day < offset + days; day += 7) {
                LinearLayout line = row();
                line.setGravity(Gravity.CENTER_VERTICAL);
                for (int col = 0; col < 7; col++) {
                    int number = day + col - offset + 1;
                    LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(0, dp(48), 1);
                    cellParams.setMargins(dp(2), dp(2), dp(2), dp(2));
                    if (number < 1 || number > days) {
                        View blank = new View(this);
                        line.addView(blank, cellParams);
                    }
                    else {
                        final LocalDate date = shownMonth.atDay(number);
                        boolean hasFlights = dates.contains(date);
                        Button cell = button(String.valueOf(number));
                        styleCalendarDateButton(cell, hasFlights, date.equals(selectedDate), dark);
                        cell.setContentDescription(date.format(DATE_DISPLAY) + (hasFlights ? ", есть записи" : ""));
                        cell.setOnClickListener(v -> { selectedDate = date; showFlightsForDate(date); });
                        line.addView(cell, cellParams);
                    }
                }
                calendarGrid.addView(line);
            }
        }
    }

    private void styleCalendarDateButton(Button button, boolean hasFlights, boolean selected, boolean dark) {
        button.setTextSize(16);
        button.setTextColor(hasFlights
                ? (dark ? Color.rgb(255, 226, 226) : Color.rgb(135, 28, 38))
                : (dark ? Color.WHITE : Color.rgb(20, 38, 58)));
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, 0);
        GradientDrawable background = new GradientDrawable();
        int fill;
        if (hasFlights) {
            fill = selected
                    ? (dark ? Color.rgb(132, 42, 52) : Color.rgb(255, 202, 207))
                    : (dark ? Color.rgb(71, 35, 43) : Color.rgb(255, 232, 234));
        } else {
            fill = dark ? Color.rgb(13, 35, 59) : Color.rgb(249, 251, 253);
        }
        background.setColor(fill);
        background.setCornerRadius(dp(10));
        background.setStroke(dp(hasFlights ? 2 : 1), hasFlights
                ? Color.rgb(235, 65, 75)
                : (dark ? Color.rgb(53, 105, 151) : Color.rgb(145, 169, 191)));
        button.setBackground(background);
    }

    private void showFlightsForDate(LocalDate date) {
        currentPage = Page.DAY_LIST;
        selectedDate = date;
        screen("Полёты " + date.format(DATE_LONG_RU) + ":");
        content.removeViewAt(0);
        boolean dark = isFormDark();
        TextView heading = label("Полёты " + date.format(DATE_LONG_RU) + ":");
        heading.setTextSize(26);
        heading.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        heading.setGravity(Gravity.CENTER);
        content.addView(heading, new LinearLayout.LayoutParams(-1, dp(54)));
        applyHomeTheme(dark);
        repository.getFlightsForDate(date, new RepositoryCallback<List<Flight>>() {
            @Override public void onSuccess(List<Flight> flights) {
                List<Flight> dayRecords = flightsOfType(flights, FlightType.DAY);
                List<Flight> nightRecords = flightsOfType(flights, FlightType.NIGHT);
                if (dayRecords.isEmpty() && nightRecords.isEmpty()) {
                    TextView empty = label("На эту дату записей нет.");
                    empty.setTextColor(dark ? Color.rgb(190, 213, 232) : Color.rgb(62, 82, 101));
                    content.addView(empty);
                } else {
                    addDailyTypeRow(date, FlightType.DAY, dayRecords);
                    addDailyTypeRow(date, FlightType.NIGHT, nightRecords);
                }
                Button add = button("Добавить запись");
                styleHomeMenuButton(add, dark);
                add.setOnClickListener(v -> showFlightForm(null, date));
                content.addView(add);
            }
            @Override public void onError(Exception error) { showMessage("Не удалось загрузить записи."); }
        });
    }

    private List<Flight> flightsOfType(List<Flight> flights, FlightType type) {
        List<Flight> matching = new ArrayList<>();
        for (Flight flight : flights) {
            if (flight.getType() == type) matching.add(flight);
        }
        return matching;
    }

    private void addDailyTypeRow(LocalDate date, FlightType type, List<Flight> flights) {
        if (flights.isEmpty()) return;
        int flightCount = 0;
        int durationMinutes = 0;
        for (Flight flight : flights) {
            flightCount += flight.getFlightCount();
            durationMinutes += flight.getDurationMinutes();
        }

        boolean dark = isFormDark();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(8), dp(8), dp(8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(13, 35, 59) : Color.rgb(235, 243, 249));
        background.setCornerRadius(dp(14));
        background.setStroke(dp(1), dark ? Color.rgb(53, 105, 151) : Color.rgb(153, 180, 202));
        card.setBackground(background);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(8);

        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView summary = new TextView(this);
        summary.setText(dailyFlightDescription(type, flightCount) + ", налёт "
                + durationDescription(durationMinutes));
        summary.setTextSize(17);
        summary.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        summary.setPadding(0, dp(5), dp(4), dp(5));
        line.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));

        View edit = dailyActionButton("✎", "редакт.", "Редактировать " + dailyTypeName(type),
                dark ? Color.rgb(150, 210, 255) : Color.rgb(0, 110, 190),
                () -> editDailyType(date, type, flights));
        line.addView(edit, new LinearLayout.LayoutParams(dp(58), dp(50)));
        View delete = dailyActionButton("×", "удал.", "Удалить " + dailyTypeName(type),
                Color.rgb(225, 48, 57), () -> confirmDeleteDailyType(date, type, flights));
        line.addView(delete, new LinearLayout.LayoutParams(dp(58), dp(50)));
        card.addView(line);
        content.addView(card, cardParams);
    }

    private View dailyActionButton(String symbol, String caption, String description,
                                   int color, Runnable action) {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.VERTICAL);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);
        TextView icon = new TextView(this);
        icon.setText(symbol);
        icon.setTextSize(22);
        icon.setTextColor(color);
        icon.setGravity(Gravity.CENTER);
        icon.setIncludeFontPadding(false);
        TextView label = new TextView(this);
        label.setText(caption);
        label.setTextSize(10);
        label.setTextColor(color);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        button.addView(icon, new LinearLayout.LayoutParams(-1, dp(27)));
        button.addView(label, new LinearLayout.LayoutParams(-1, dp(15)));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void editDailyType(LocalDate date, FlightType type, List<Flight> flights) {
        if (flights.size() == 1) {
            showFlightForm(flights.get(0), null);
            return;
        }
        String[] choices = new String[flights.size()];
        for (int i = 0; i < flights.size(); i++) {
            Flight flight = flights.get(i);
            choices[i] = (i + 1) + ". " + flight.getFlightCount() + " пол. · налёт "
                    + durationDescription(flight.getDurationMinutes()) + (flight.isBp() ? " · БП" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("Выберите запись для редактирования")
                .setItems(choices, (dialog, index) -> showFlightForm(flights.get(index), null))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void confirmDeleteDailyType(LocalDate date, FlightType type, List<Flight> flights) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить " + dailyTypeName(type) + "?")
                .setMessage("Будут удалены все записи этой категории за " + date.format(DATE_DISPLAY) + ".")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    List<Long> ids = new ArrayList<>();
                    for (Flight flight : flights) ids.add(flight.getId());
                    repository.deleteFlights(ids, new RepositoryCallback<Integer>() {
                        @Override public void onSuccess(Integer deleted) {
                            showMessage(deleted > 0 ? "Записи удалены." : "Записи уже удалены.");
                            showFlightsForDate(date);
                        }
                        @Override public void onError(Exception error) {
                            showMessage("Не удалось удалить записи.");
                        }
                    });
                })
                .show();
    }

    private String dailyTypeName(FlightType type) {
        return type == FlightType.DAY ? "дневные полёты" : "ночные полёты";
    }

    private String dailyFlightDescription(FlightType type, int count) {
        String adjective;
        if (count % 100 >= 11 && count % 100 <= 14) adjective = type == FlightType.DAY ? "дневных" : "ночных";
        else if (count % 10 == 1) adjective = type == FlightType.DAY ? "дневной" : "ночной";
        else adjective = type == FlightType.DAY ? "дневных" : "ночных";
        return count + " " + adjective + " " + pluralWord(count, "полёт", "полёта", "полётов");
    }

    private String durationDescription(int totalMinutes) {
        int hours = totalMinutes / 60;
        int minutes = totalMinutes % 60;
        if (hours == 0) return plural(minutes, "минута", "минуты", "минут");
        String result = plural(hours, "час", "часа", "часов");
        if (minutes > 0) result += " " + plural(minutes, "минута", "минуты", "минут");
        return result;
    }

    private String plural(int number, String one, String few, String many) {
        return number + " " + pluralWord(number, one, few, many);
    }

    private String pluralWord(int number, String one, String few, String many) {
        int lastTwo = number % 100;
        if (lastTwo >= 11 && lastTwo <= 14) return many;
        switch (number % 10) {
            case 1: return one;
            case 2:
            case 3:
            case 4: return few;
            default: return many;
        }
    }

    private void showSettings() {
        currentPage = Page.SETTINGS;
        screen("Настройки");
        content.removeViewAt(0);
        content.setGravity(Gravity.TOP);
        boolean dark = isFormDark();
        content.addView(new View(this), new LinearLayout.LayoutParams(1, dp(30)));
        TextView heading = label("Настройки");
        heading.setTextSize(26);
        heading.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        heading.setGravity(Gravity.CENTER);
        content.addView(heading, new LinearLayout.LayoutParams(-1, dp(54)));

        String uriText = getPreferences(MODE_PRIVATE).getString("export_folder", null);
        TextView folderStatus = label(uriText == null
                ? "Папка таблицы не выбрана." : "Папка таблицы выбрана.");
        folderStatus.setTextSize(18);
        folderStatus.setGravity(Gravity.CENTER);
        folderStatus.setTextColor(uriText == null
                ? Color.rgb(220, 55, 65)
                : (dark ? Color.rgb(100, 220, 145) : Color.rgb(25, 135, 75)));
        content.addView(folderStatus, new LinearLayout.LayoutParams(-1, -2));

        Button choose = button("Выбрать папку для таблицы");
        styleHomeMenuButton(choose, dark);
        content.addView(choose);
        choose.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            folderPicker.launch(intent);
        });
        Button openFolder = button("Открыть папку с таблицами");
        styleHomeMenuButton(openFolder, dark);
        content.addView(openFolder);
        openFolder.setOnClickListener(v -> openExportFolder(uriText));
        Button saveToTable = button("Сохранить в таблицу");
        styleHomeMenuButton(saveToTable, dark);
        content.addView(saveToTable);
        saveToTable.setOnClickListener(v -> exportFlights());
        Button general = button("Общее");
        styleHomeMenuButton(general, dark);
        content.addView(general);
        general.setOnClickListener(v -> showGeneralSettings());
        applyHomeTheme(dark);
    }

    private void showGeneralSettings() {
        currentPage = Page.GENERAL;
        screen("Общее");
        content.removeViewAt(0);
        content.setGravity(Gravity.TOP);
        boolean dark = isFormDark();
        TextView heading = label("Общее");
        heading.setTextSize(26);
        heading.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        heading.setGravity(Gravity.CENTER);
        content.addView(heading, new LinearLayout.LayoutParams(-1, dp(54)));

        Map<String, EditText[]> generalFields = new HashMap<>();
        addGeneralGroup("Общий налёт", "overall_time", true, generalFields, dark);
        addGeneralGroup("Общее количество полётов", "overall_flights", false, generalFields, dark);
        addGeneralGroup("Общий налёт на боевое применение", "bp_time", true, generalFields, dark);
        addGeneralGroup("Общее количество полётов на боевое применение", "bp_flights", false, generalFields, dark);

        Button saveGeneral = button("Сохранить");
        saveGeneral.setTextSize(22);
        saveGeneral.setGravity(Gravity.CENTER);
        saveGeneral.setTextColor(Color.WHITE);
        saveGeneral.setMinHeight(dp(62));
        saveGeneral.setPadding(dp(16), 0, dp(16), 0);
        saveGeneral.setStateListAnimator(null);
        saveGeneral.setElevation(0f);
        GradientDrawable saveBackground = new GradientDrawable();
        saveBackground.setColor(Color.rgb(20, 150, 65));
        saveBackground.setCornerRadius(dp(40));
        saveBackground.setStroke(dp(1), Color.rgb(67, 220, 112));
        saveGeneral.setBackground(saveBackground);
        FrameLayout saveContainer = new FrameLayout(this);
        saveContainer.setClipChildren(false);
        saveContainer.addView(saveGeneral, new FrameLayout.LayoutParams(-1, -1));
        ImageView saveIcon = new ImageView(this);
        saveIcon.setImageResource(R.drawable.save_floppy_user);
        saveIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        saveIcon.setElevation(dp(2));
        saveContainer.addView(saveIcon, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.START));
        saveContainer.addOnLayoutChangeListener((view, left, top, right, bottom,
                                                  oldLeft, oldTop, oldRight, oldBottom) -> {
            int iconLeft = Math.round((right - left - saveGeneral.getPaint().measureText(
                    saveGeneral.getText().toString())) / 2f - dp(28) - dp(8));
            int iconTop = (bottom - top - dp(28)) / 2;
            FrameLayout.LayoutParams iconLayout = (FrameLayout.LayoutParams) saveIcon.getLayoutParams();
            if (iconLayout.leftMargin != iconLeft || iconLayout.topMargin != iconTop) {
                iconLayout.leftMargin = iconLeft;
                iconLayout.topMargin = iconTop;
                saveIcon.setLayoutParams(iconLayout);
            }
        });
        LinearLayout.LayoutParams saveContainerParams = new LinearLayout.LayoutParams(-1, dp(62));
        saveContainerParams.topMargin = dp(5);
        content.addView(saveContainer, saveContainerParams);
        content.addView(new View(this), new LinearLayout.LayoutParams(1, dp(36)));
        saveGeneral.setOnClickListener(v -> {
            android.content.SharedPreferences.Editor editor = getPreferences(MODE_PRIVATE).edit();
            try {
                for (Map.Entry<String, EditText[]> entry : generalFields.entrySet()) {
                    EditText[] inputs = entry.getValue();
                    int first = parseNonNegative(inputs[0]);
                    if (inputs.length == 2) {
                        int minutes = parseNonNegative(inputs[1]);
                        if (minutes > 59) throw new IllegalArgumentException("Минуты должны быть от 0 до 59.");
                        editor.putInt("general_" + entry.getKey(), first * 60 + minutes);
                    } else {
                        editor.putInt("general_" + entry.getKey(), first);
                    }
                }
                editor.apply();
                showMessage("Общие показатели сохранены.");
            } catch (IllegalArgumentException error) {
                showMessage(error.getMessage());
            }
        });
        applyHomeTheme(dark);
    }

    private void addGeneralGroup(String title, String key, boolean duration,
                                 Map<String, EditText[]> fields, boolean dark) {
        TextView groupTitle = label(title);
        groupTitle.setTextSize(17);
        groupTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        groupTitle.setTextColor(dark ? Color.rgb(226, 239, 250) : Color.rgb(28, 54, 78));
        groupTitle.setPadding(0, dp(8), 0, dp(6));
        content.addView(groupTitle, new LinearLayout.LayoutParams(-1, -2));
        TextView sum = label("");
        sum.setTextSize(15);
        sum.setTypeface(null, android.graphics.Typeface.BOLD);
        sum.setTextColor(dark ? Color.rgb(99, 220, 147) : Color.rgb(26, 135, 76));
        sum.setPadding(0, 0, 0, dp(5));
        content.addView(sum, new LinearLayout.LayoutParams(-1, dp(30)));
        addGeneralRow("День", key + "_day", duration, fields, dark);
        addGeneralRow("Ночь", key + "_night", duration, fields, dark);

        EditText[] day = fields.get(key + "_day");
        EditText[] night = fields.get(key + "_night");
        Runnable updateSum = () -> {
            int total;
            if (duration) {
                total = safeNumber(day[0]) * 60 + safeNumber(day[1])
                        + safeNumber(night[0]) * 60 + safeNumber(night[1]);
                sum.setText("Сумма: " + total / 60 + " ч "
                        + String.format(Locale.ROOT, "%02d", total % 60) + " мин");
            } else {
                total = safeNumber(day[0]) + safeNumber(night[0]);
                sum.setText("Сумма: " + plural(total, "полёт", "полёта", "полётов"));
            }
        };
        for (EditText[] row : new EditText[][]{day, night}) {
            for (EditText field : row) addGeneralSumWatcher(field, updateSum);
        }
        updateSum.run();
    }

    private void addGeneralSumWatcher(EditText field, Runnable update) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) { update.run(); }
        });
    }

    private int safeNumber(EditText field) {
        try {
            String value = field.getText().toString().trim();
            return value.isEmpty() ? 0 : Math.max(0, Integer.parseInt(value));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void addGeneralRow(String title, String key, boolean duration,
                               Map<String, EditText[]> fields, boolean dark) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = label(title);
        label.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        label.setPadding(0, 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(dp(62), -2));
        int saved = getPreferences(MODE_PRIVATE).getInt("general_" + key, 0);
        EditText first = generalInput(duration ? "ч" : "0", saved / (duration ? 60 : 1), dark);
        row.addView(first, new LinearLayout.LayoutParams(0, dp(52), 1));
        if (duration) {
            TextView hourUnit = label("ч");
            hourUnit.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
            hourUnit.setGravity(Gravity.CENTER);
            hourUnit.setPadding(0, 0, 0, 0);
            row.addView(hourUnit, new LinearLayout.LayoutParams(dp(30), -2));
            EditText minute = generalInput("мин", saved % 60, dark);
            row.addView(minute, new LinearLayout.LayoutParams(0, dp(52), 1));
            TextView minuteUnit = label("мин");
            minuteUnit.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
            minuteUnit.setGravity(Gravity.CENTER);
            minuteUnit.setPadding(0, 0, 0, 0);
            row.addView(minuteUnit, new LinearLayout.LayoutParams(dp(42), -2));
            fields.put(key, new EditText[]{first, minute});
        } else {
            fields.put(key, new EditText[]{first});
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(52));
        rowParams.bottomMargin = dp(8);
        content.addView(row, rowParams);
    }

    private EditText generalInput(String hint, int value, boolean dark) {
        EditText edit = input(hint, InputType.TYPE_CLASS_NUMBER);
        edit.setText(String.valueOf(value));
        edit.setTextSize(17);
        edit.setGravity(Gravity.CENTER);
        edit.setTextColor(dark ? Color.WHITE : Color.rgb(20, 38, 58));
        edit.setHintTextColor(dark ? Color.rgb(160, 185, 208) : Color.rgb(100, 120, 140));
        edit.setPadding(dp(6), 0, dp(6), 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? Color.rgb(13, 35, 59) : Color.WHITE);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), dark ? Color.rgb(53, 105, 151) : Color.rgb(145, 169, 191));
        edit.setBackground(background);
        return edit;
    }

    private int parseNonNegative(EditText edit) {
        String text = edit.getText().toString().trim();
        int value = text.isEmpty() ? 0 : Integer.parseInt(text);
        if (value < 0) throw new IllegalArgumentException("Значения не могут быть отрицательными.");
        return value;
    }

    private void openExportFolder(String uriText) {
        if (uriText == null) {
            showMessage("Сначала выберите папку для таблиц.");
            return;
        }
        try {
            Uri folder = Uri.parse(uriText);
            Uri folderDocument = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                    folder, android.provider.DocumentsContract.getTreeDocumentId(folder));
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(folderDocument, android.provider.DocumentsContract.Document.MIME_TYPE_DIR);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception error) {
            AppLogger.error("Не удалось открыть папку с таблицами", error);
            showMessage("Не удалось открыть папку. Откройте её в приложении Файлы.");
        }
    }

    private void exportFlights() {
        String saved = getPreferences(MODE_PRIVATE).getString("export_folder", null);
        if (saved == null) { showMessage("Сначала выберите папку для экспорта."); return; }
        repository.getDatesWithFlights(new RepositoryCallback<List<LocalDate>>() {
            @Override public void onSuccess(List<LocalDate> dates) { exportByDates(Uri.parse(saved), dates, 0, new ArrayList<>()); }
            @Override public void onError(Exception error) { showMessage("Не удалось получить даты записей."); }
        });
    }

    private void exportByDates(Uri folder, List<LocalDate> dates, int position, List<Flight> flights) {
        if (position < dates.size()) {
            repository.getFlightsForDate(dates.get(position), new RepositoryCallback<List<Flight>>() {
                @Override public void onSuccess(List<Flight> found) { flights.addAll(found); exportByDates(folder, dates, position + 1, flights); }
                @Override public void onError(Exception error) { showMessage("Не удалось собрать записи для экспорта."); }
            });
            return;
        }
        try {
            Set<Integer> years = new TreeSet<>();
            for (Flight flight : flights) years.add(flight.getDate().getYear());
            if (years.isEmpty()) years.add(LocalDate.now().getYear());
            for (int year : years) {
                Uri file = findOrCreateWorkbook(folder, year);
                try (OutputStream out = getContentResolver().openOutputStream(file, "wt")) {
                    if (out == null) throw new IllegalStateException("Не удалось открыть таблицу за " + year + " год.");
                    writeExcelWorkbook(out, flights, year);
                }
            }
            showMessage("Данные сохранены в таблицы по годам.");
        } catch (Exception error) {
            AppLogger.error("Не удалось экспортировать таблицу полётов", error);
            showMessage("Ошибка экспорта: " + (error.getMessage() == null ? "не удалось записать файл." : error.getMessage()));
        }
    }

    private Uri findOrCreateWorkbook(Uri folder, int year) throws Exception {
        String workbookName = "Учет налета за " + year + " год.xlsx";
        String rootDocumentId = android.provider.DocumentsContract.getTreeDocumentId(folder);
        Uri children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(folder, rootDocumentId);
        String[] columns = {
                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
        };
        try (Cursor cursor = getContentResolver().query(children, columns, null, null, null)) {
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameColumn = cursor.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                while (cursor.moveToNext()) {
                    if (workbookName.equals(cursor.getString(nameColumn))) {
                        return android.provider.DocumentsContract.buildDocumentUriUsingTree(
                                folder, cursor.getString(idColumn));
                    }
                }
            }
        }
        Uri parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(folder, rootDocumentId);
        Uri created = android.provider.DocumentsContract.createDocument(
                getContentResolver(), parent, XLSX_MIME_TYPE, workbookName);
        if (created == null) throw new IllegalStateException("Не удалось создать таблицу в выбранной папке.");
        return created;
    }

    /** Записывает сводные значения в копию пользовательского шаблона, сохраняя его оформление. */
    private void writeExcelWorkbook(OutputStream output, List<Flight> flights, int year) throws Exception {
        try (InputStream template = getAssets().open(TEMPLATE_ASSET);
             ZipInputStream source = new ZipInputStream(template, StandardCharsets.UTF_8);
             ZipOutputStream target = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = source.getNextEntry()) != null) {
                ZipEntry copy = new ZipEntry(entry.getName());
                if (entry.getTime() > 0) copy.setTime(entry.getTime());
                target.putNextEntry(copy);
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())
                        || "xl/worksheets/sheet2.xml".equals(entry.getName())) {
                    boolean bpSheet = "xl/worksheets/sheet2.xml".equals(entry.getName());
                    byte[] sheet = readZipEntry(source);
                    target.write(updateTemplateSheet(sheet, buildTemplateValues(flights, year, bpSheet)));
                } else {
                    int count;
                    while ((count = source.read(buffer)) != -1) target.write(buffer, 0, count);
                }
                target.closeEntry();
                source.closeEntry();
            }
            target.finish();
        }
    }

    private Map<String, String> buildTemplateValues(List<Flight> flights, int year, boolean bpSheet) {
        int[] dayMinutes = new int[13];
        int[] nightMinutes = new int[13];
        int[] dayFlights = new int[13];
        int[] nightFlights = new int[13];
        for (Flight flight : flights) {
            // Во вкладке «Налет» учитываются все полёты; вкладка «БП» содержит только их БП-подмножество.
            if (flight.getDate().getYear() != year || (bpSheet && !flight.isBp())) continue;
            int month = flight.getDate().getMonthValue();
            if (flight.getType() == FlightType.DAY) {
                dayMinutes[month] += flight.getDurationMinutes();
                dayFlights[month] += flight.getFlightCount();
            } else {
                nightMinutes[month] += flight.getDurationMinutes();
                nightFlights[month] += flight.getFlightCount();
            }
        }

        Map<String, String> values = new HashMap<>();
        int totalYearDayMinutes = 0, totalYearNightMinutes = 0;
        int totalYearDayFlights = 0, totalYearNightFlights = 0;
        int cumulativeDayMinutes = 0, cumulativeNightMinutes = 0;
        int cumulativeDayFlights = 0, cumulativeNightFlights = 0;
        boolean includeGeneral = year == LocalDate.now().getYear();
        int generalDayMinutes = includeGeneral ? getPreferences(MODE_PRIVATE).getInt(
                "general_" + (bpSheet ? "bp_time" : "overall_time") + "_day", 0) : 0;
        int generalNightMinutes = includeGeneral ? getPreferences(MODE_PRIVATE).getInt(
                "general_" + (bpSheet ? "bp_time" : "overall_time") + "_night", 0) : 0;
        int generalDayFlights = includeGeneral ? getPreferences(MODE_PRIVATE).getInt(
                "general_" + (bpSheet ? "bp_flights" : "overall_flights") + "_day", 0) : 0;
        int generalNightFlights = includeGeneral ? getPreferences(MODE_PRIVATE).getInt(
                "general_" + (bpSheet ? "bp_flights" : "overall_flights") + "_night", 0) : 0;
        for (int month = 1; month <= 12; month++) {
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
            putExcelTime(values, "H" + row, cumulativeMinutes);
            values.put("I" + row, String.valueOf(cumulativeFlights));
            putExcelTime(values, "J" + row, cumulativeMinutes);
            putExcelTime(values, "K" + row, cumulativeDayMinutes + generalDayMinutes);
            putExcelTime(values, "M" + row, cumulativeNightMinutes + generalNightMinutes);
            values.put("O" + row, String.valueOf(cumulativeFlights));
            values.put("P" + row, String.valueOf(cumulativeDayFlights + generalDayFlights));
            values.put("Q" + row, String.valueOf(cumulativeNightFlights + generalNightFlights));
        }

        // Итоги 17-й строки считаются суммированием значений всех 12 месяцев.
        for (int month = 1; month <= 12; month++) {
            totalYearDayMinutes += dayMinutes[month];
            totalYearNightMinutes += nightMinutes[month];
            totalYearDayFlights += dayFlights[month];
            totalYearNightFlights += nightFlights[month];
        }

        // На вкладке «БП» шаблон не содержит строки «Итого за год» (строка 17).
        // Накопительные значения БП уже записаны в месячных строках H:Q.
        if (!bpSheet) {
            putExcelTime(values, "B17", totalYearDayMinutes + totalYearNightMinutes + generalDayMinutes + generalNightMinutes);
            putExcelTime(values, "C17", totalYearDayMinutes + generalDayMinutes);
            putExcelTime(values, "D17", totalYearNightMinutes + generalNightMinutes);
            values.put("E17", String.valueOf(totalYearDayFlights + totalYearNightFlights + generalDayFlights + generalNightFlights));
            values.put("F17", String.valueOf(totalYearDayFlights + generalDayFlights));
            values.put("G17", String.valueOf(totalYearNightFlights + generalNightFlights));
        }
        return values;
    }

    private void putExcelTime(Map<String, String> values, String cell, int totalMinutes) {
        values.put(cell, Double.toString(totalMinutes / 1440.0));
    }

    private byte[] readZipEntry(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    private byte[] updateTemplateSheet(byte[] sheetXml, Map<String, String> values) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document document = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(sheetXml));
        NodeList cells = document.getElementsByTagNameNS(SPREADSHEET_NS, "c");
        Map<String, Element> cellsByAddress = new HashMap<>();
        for (int index = 0; index < cells.getLength(); index++) {
            Element cell = (Element) cells.item(index);
            cellsByAddress.put(cell.getAttribute("r"), cell);
        }
        for (Map.Entry<String, String> value : values.entrySet()) {
            Element cell = cellsByAddress.get(value.getKey());
            if (cell == null) throw new IllegalStateException("В шаблоне не найдена ячейка " + value.getKey());
            NodeList cachedValues = cell.getElementsByTagNameNS(SPREADSHEET_NS, "v");
            Element cachedValue;
            if (cachedValues.getLength() > 0) {
                cachedValue = (Element) cachedValues.item(0);
            } else {
                cachedValue = document.createElementNS(SPREADSHEET_NS, "v");
                cell.appendChild(cachedValue);
            }
            cachedValue.setTextContent(value.getValue());
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        javax.xml.transform.Transformer transformer = TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes");
        transformer.transform(new DOMSource(document), new StreamResult(output));
        return output.toByteArray();
    }

    private void screen(String title) {
        calendarMonthArea = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18); content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            content.setPadding(padding, padding + systemBars.top, padding,
                    padding + systemBars.bottom + dp(24));
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(scroll);
        SwipeBackFrame swipeFrame = new SwipeBackFrame(this);
        swipeFrame.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
        scroll.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        swipeFrame.addView(scroll);
        setContentView(swipeFrame);
        TextView heading = label(title); heading.setTextSize(24); heading.setGravity(Gravity.CENTER);
        content.addView(heading);
    }

    /** Возврат срабатывает слева направо у края, а в календаре — на свободной области. */
    private final class SwipeBackFrame extends FrameLayout {
        private float startX;
        private float startY;
        private boolean backSwipeTracking;
        private boolean backGesture;

        SwipeBackFrame(android.content.Context context) { super(context); }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                startX = event.getX();
                startY = event.getY();
                backSwipeTracking = currentPage == Page.CALENDAR
                        ? isOutsideCalendarArea(event.getRawX(), event.getRawY())
                        : startX <= dp(40);
                backGesture = false;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && backSwipeTracking) {
                float dx = event.getX() - startX;
                float dy = event.getY() - startY;
                backGesture = dx >= dp(72) && dx > Math.abs(dy) * 1.25f;
                return backGesture;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                if (backGesture) navigateBack();
                backSwipeTracking = false;
                backGesture = false;
                return true;
            }
            return backSwipeTracking || super.onTouchEvent(event);
        }

        private boolean isOutsideCalendarArea(float rawX, float rawY) {
            if (calendarMonthArea == null) return false;
            int[] location = new int[2];
            calendarMonthArea.getLocationOnScreen(location);
            return rawX < location[0] || rawX > location[0] + calendarMonthArea.getWidth()
                    || rawY < location[1] || rawY > location[1] + calendarMonthArea.getHeight();
        }
    }
    private Button menu(String text, Runnable action) {
        Button menuButton = button(text);
        menuButton.setOnClickListener(v -> action.run());
        content.addView(menuButton);
        return menuButton;
    }
    private void fieldLabel(String text) { content.addView(label(text)); }
    private TextView label(String text) { TextView t = new TextView(this); t.setText(text); t.setTextSize(16); t.setPadding(0, dp(8), 0, dp(4)); return t; }
    private EditText input(String hint, int type) { EditText e = new EditText(this); e.setSingleLine(true); e.setHint(hint); e.setInputType(type); return e; }
    private RadioButton radio(String text) { RadioButton b = new RadioButton(this); b.setText(text); b.setId(View.generateViewId()); return b; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1); }
    private Button button(String text) { Button b = new Button(this); b.setText(text); b.setAllCaps(false); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(5); b.setLayoutParams(p); return b; }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
    private int requiredNumber(EditText e, String error) { if (e.getText().toString().trim().isEmpty()) throw new IllegalArgumentException(error); return Integer.parseInt(e.getText().toString().trim()); }
    private int optionalNumber(EditText e) { String s = e.getText().toString().trim(); return s.isEmpty() ? 0 : Integer.parseInt(s); }
    private String time(int minutes) { return String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60); }
    private void showMessage(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    private static final class AddFlightViewModelFactory implements ViewModelProvider.Factory {
        private final FlightRepository repository;
        AddFlightViewModelFactory(FlightRepository repository) { this.repository = repository; }
        @Override @SuppressWarnings("unchecked") public <T extends ViewModel> T create(Class<T> type) {
            if (type.isAssignableFrom(AddFlightViewModel.class)) return (T) new AddFlightViewModel(repository);
            throw new IllegalArgumentException("Неизвестный тип ViewModel");
        }
    }
}
