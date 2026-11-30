package ru.miet.activitycontroller.ui;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Window;
import ru.miet.activitycontroller.core.AppSettings;

public class ThemeManager
{
    // Необходимые поля
    private static final String CSS_PATH = "/ru/miet/activitycontroller/styles/styles.css";
    private static boolean isDarkTheme = AppSettings.isDarkTheme();
    private static MapController mapController;

    // Регает главный контроллер
    public static void registerMapController(MapController controller)
    {
        mapController = controller;
    }

    // Устанавливает стили на каждую сцену при открытии
    public static void applyToScene(Scene scene)
    {
        String cssUrl = ThemeManager.class.getResource(CSS_PATH).toExternalForm();
        if (!scene.getStylesheets().contains(cssUrl))
        {
            scene.getStylesheets().add(cssUrl);
        }
        applyRootStyle(scene.getRoot());
    }

    // Устанавливает стили в корневой узел (чтобы em правильно рассчитали размеры)
    // и ставит светлую или темную тему
    public static void applyRootStyle(Parent root)
    {
        if (root == null) return;

        double baseFontSize = LayoutScale.scaled(14.0);
        root.setStyle(String.format(java.util.Locale.US, "-fx-font-size: %.2fpx;", baseFontSize));

        root.getStyleClass().remove("dark");
        if (isDarkTheme)
        {
            root.getStyleClass().add("dark");
        }
    }

    // Применяет темную тему
    public static void setDarkTheme(boolean dark)
    {
        isDarkTheme = dark;
        for (Window window : Window.getWindows())
        {
            if (window.getScene() != null) {
                applyRootStyle(window.getScene().getRoot());
            }
        }
        if (mapController != null)
        {
            mapController.updateMapTheme(dark);
        }
    }

    // Геттер темы
    public static boolean isDarkTheme()
    {
        return isDarkTheme;
    }
}
