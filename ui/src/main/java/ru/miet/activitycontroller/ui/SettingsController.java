package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.AppSettings;

public class SettingsController
{
    // FXML поля
    @FXML private HBox switchThemeBox;
    @FXML private Label switchThemeLabel;
    @FXML private ToggleButton themeSwitch;
    @FXML private Button saveButton;
    @FXML private TextField warningThresholdField;

    // Флаг темной темы
    private boolean initialDarkTheme;

    // ИНИЦИАЛИЗАЦИЯ
    @FXML
    public void initialize()
    {
        initialDarkTheme = ThemeManager.isDarkTheme();
        themeSwitch.setSelected(initialDarkTheme);
        updateSwitchVisuals(initialDarkTheme);
        warningThresholdField.setText(String.valueOf(AppSettings.getWarningThresholdSec()));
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

            // Сохраняем порог WARNING
            AppSettings.setWarningThresholdSec(threshold);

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
}
