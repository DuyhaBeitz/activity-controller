package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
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

    // Флаг темной темы
    private boolean initialDarkTheme;

    // ИНИЦИАЛИЗАЦИЯ
    @FXML
    public void initialize()
    {
        initialDarkTheme = ThemeManager.isDarkTheme();
        themeSwitch.setSelected(initialDarkTheme);
        updateSwitchVisuals(initialDarkTheme);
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
        boolean selectedDark = themeSwitch.isSelected();
        initialDarkTheme = selectedDark;
        AppSettings.setDarkTheme(selectedDark);
        ThemeManager.setDarkTheme(selectedDark);
        closeWindow();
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
