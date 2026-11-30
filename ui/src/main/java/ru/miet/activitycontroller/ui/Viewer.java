package ru.miet.activitycontroller.ui;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;
import javafx.application.Platform;
import javafx.stage.Stage;

public class Viewer extends Application
{
    // ЗАПУСК ПРИЛОЖЕНИЯ И ПОДГРУЗКА ИНТЕРФЕЙСА
    @Override 
    public void start(Stage stage) throws Exception
    {
        System.setProperty("sun.net.http.allowRestrictedHeaders", "true");

        // Запускаем главный контроллер
        FXMLLoader mapLoader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/scene.fxml"));
        Parent mapRoot = mapLoader.load();
        MapController mapController = mapLoader.getController();

        // Запускаем контроллер страницы информации
        FXMLLoader listLoader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/allservers_scene.fxml"));
        Parent listRoot = listLoader.load();
        AllServersController listController = listLoader.getController();

        // Устанавливаем зависимости в контроллеры
        listController.setDependencies(mapController);
        mapController.setAllServersController(listController);
        
        // Переключатель между слоями (страницами)
        StackPane rootStack = new StackPane();
        rootStack.getChildren().addAll(mapRoot, listRoot);
        listRoot.setVisible(false);

        // Открываем главную страницу
        Scene scene = new Scene(rootStack);
        ThemeManager.applyToScene(scene);
        stage.setTitle("Мониторинг работоспособности сервисов");
        stage.setScene(scene);

        javafx.stage.Screen screen = javafx.stage.Screen.getPrimary();
        javafx.geometry.Rectangle2D bounds = screen.getVisualBounds();

        // Передаем размеры
        stage.setX(bounds.getMinX());
        stage.setY(bounds.getMinY());
        stage.setWidth(bounds.getWidth());
        stage.setHeight(bounds.getHeight());

        // Закрытие приложения
        stage.setOnCloseRequest(windowEvent -> {
            System.out.println("Закрытие приложения. Очищаем ресурсы...");

            // Останавливаем мониторинг
            if (mapController != null)
            {
                mapController.shutdownMonitoring();
            }

            // Ливаем
            javafx.application.Platform.exit();
            System.exit(0);
        });

        stage.show();
    }

    // Если вызываем в FX-потоке - открываем модалку ошибки
    // Иначе встаем в очередь и ждем окончания задания или фонового процесса
    public static void showErrorAlert(String title, String content) 
    {
        if (Platform.isFxApplicationThread())
        {
            executeAlert(title, content);
        }
        else
        {
            Platform.runLater(() -> executeAlert(title, content));
        }
    }

    // Метод, показывающий модалку при ошибке
    private static void executeAlert(String title, String content)
    {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }
}