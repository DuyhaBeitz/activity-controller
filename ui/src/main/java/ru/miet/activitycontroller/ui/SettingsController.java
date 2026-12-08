package ru.miet.activitycontroller.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.AppSettings;
import ru.miet.activitycontroller.core.ChartRange;

public class SettingsController
{
    // FXML поля
    @FXML private HBox switchThemeBox;
    @FXML private Label switchThemeLabel;
    @FXML private ToggleButton themeSwitch;
    @FXML private Button saveButton;
    @FXML private TextField warningThresholdField;
    @FXML private Label rangesTitleLabel;
    @FXML private FlowPane rangesFlowPane;
    @FXML private ComboBox<String> pollingIntervalCombo;

    // Флаг темной темы
    private boolean initialDarkTheme;

    private final Map<ToggleButton, ChartRange> rangeButtons = new LinkedHashMap<>();

    // ИНИЦИАЛИЗАЦИЯ
    @FXML
    public void initialize()
    {
        initialDarkTheme = ThemeManager.isDarkTheme();
        themeSwitch.setSelected(initialDarkTheme);
        updateSwitchVisuals(initialDarkTheme);
        initRangeSelector();
        warningThresholdField.setText(String.valueOf(AppSettings.getWarningThresholdSec()));
        initPollingIntervalSelector();
    }

    // ОБРАБОТЧИКИ
    @FXML
    private void onThemeSwitchClick()
    {
        boolean isDark = themeSwitch.isSelected();
        updateSwitchVisuals(isDark);
        ThemeManager.setDarkTheme(isDark);
    }

    @FXML
    private void onSaveSettingsClick()
    {
        try
        {
            // Поддерживаем ввод как с точкой, так и с запятой
            String rawThreshold = warningThresholdField.getText().trim().replace(',', '.');
            double threshold = Double.parseDouble(rawThreshold);

            if (threshold <= 0.0 || threshold > 60.0)
            {
                throw new IllegalArgumentException("Порог времени ответа должен быть от 0.1 до 60 секунд.");
            }

            // Сохраняем тему
            boolean selectedDark = themeSwitch.isSelected();
            initialDarkTheme = selectedDark;
            AppSettings.setDarkTheme(selectedDark);
            ThemeManager.setDarkTheme(selectedDark);

            // Сохраняем промежутки
            List<ChartRange> selectedRanges = rangeButtons.entrySet().stream()
            .filter(entry -> entry.getKey().isSelected())
            .map(Map.Entry::getValue)
            .toList();

            if (selectedRanges.size() != 4)
            {
                throw new IllegalArgumentException("Необходимо выбрать ровно 4 временных промежутка для графика.");
            }

            AppSettings.setChartRanges(selectedRanges);

            // Сохраняем порог WARNING
            AppSettings.setWarningThresholdSec(threshold);

            String selectedInterval = pollingIntervalCombo.getValue();
            if (selectedInterval != null)
            {
                int intervalSec = Integer.parseInt(selectedInterval.replaceAll("[^0-9]", ""));
                AppSettings.setPollingIntervalSec(intervalSec);
            }

            closeWindow();
        }
        catch (NumberFormatException e)
        {
            Viewer.showErrorAlert("Ошибка ввода", "Порог времени ответа должен быть числом (например, 3.0).");
        }
        catch (IllegalArgumentException e)
        {
            Viewer.showErrorAlert("Ошибка ввода", e.getMessage());
        }
    }

    // ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ
    private void updateSwitchVisuals(boolean isDark)
    {
        if (isDark)
        {
            themeSwitch.setText("ВКЛ");
            themeSwitch.getStyleClass().setAll("toggle-button", "theme-switch-on");
        }
        else
        {
            themeSwitch.setText("ВЫКЛ");
            themeSwitch.getStyleClass().setAll("toggle-button", "theme-switch-off");
        }
    }

    public void restoreIfCancelled()
    {
        if (ThemeManager.isDarkTheme() != initialDarkTheme)
        {
            ThemeManager.setDarkTheme(initialDarkTheme);
        }
    }

    private void closeWindow()
    {
        Stage stage = (Stage) switchThemeBox.getScene().getWindow();
        stage.close();
    }

    private void initRangeSelector()
    {
        rangesFlowPane.setHgap(LayoutScale.scaled(8.0));
        rangesFlowPane.setVgap(LayoutScale.scaled(8.0));

        List<ChartRange> activeRanges = AppSettings.getChartRanges();

        for (ChartRange range : ChartRange.values())
        {
            ToggleButton chip = new ToggleButton(range.getLabel());
            chip.getStyleClass().add("tag-chip");
            chip.setSelected(activeRanges.contains(range));

            chip.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                updateRangeChipsState();
            });

            rangeButtons.put(chip, range);
            rangesFlowPane.getChildren().add(chip);
        }

        updateRangeChipsState();
    }

    private void updateRangeChipsState()
    {
        long selectedCount = rangeButtons.keySet().stream().filter(ToggleButton::isSelected).count();
        rangesTitleLabel.setText("Промежутки на графике (выбрано " + selectedCount + " из 4):");

        // Если выбрано 4 — блокируем остальные, чтобы нельзя было выбрать лишний
        boolean limitReached = selectedCount >= 4;
        for (ToggleButton btn : rangeButtons.keySet())
        {
            if (!btn.isSelected())
            {
                btn.setDisable(limitReached);
            }
        }
    }

    private void initPollingIntervalSelector()
    {
        pollingIntervalCombo.getItems().setAll(
                "5 сек",
                "10 сек",
                "15 сек",
                "30 сек",
                "60 сек"
        );

        int currentSec = AppSettings.getPollingIntervalSec();
        String targetLabel = currentSec + " сек";
        if (pollingIntervalCombo.getItems().contains(targetLabel))
        {
            pollingIntervalCombo.setValue(targetLabel);
        }
        else
        {
            pollingIntervalCombo.setValue("5 сек");
        }
    }
}
