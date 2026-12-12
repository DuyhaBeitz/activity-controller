package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.PingResult;
import ru.miet.activitycontroller.core.Pinger;
import ru.miet.activitycontroller.core.Database.ServerResult;
import ru.miet.activitycontroller.core.ServerStatus;
import javafx.scene.layout.Region;
import javafx.concurrent.Task;
import ru.miet.activitycontroller.core.SystemTag;

public class ServerDetailsController
{
    // FXML поля
    @FXML private VBox rootLayout;
    @FXML private Label titleLabel;
    @FXML private Label statusLabel;
    @FXML private HBox switchBox;
    @FXML private Label switchLabel;
    @FXML private ToggleButton statusSwitch;
    @FXML private VBox notesBox;
    @FXML private TextArea notesArea;
    @FXML private VBox buttonsBox;
    @FXML private Button diagnosticButton;
    @FXML private Button deleteButton;
    @FXML private Button closeButton;

    // Остальные поля
    private ServerResult server;
    private Database database;
    private MapController mapController;
    private Stage stage;

    // ЗАВИСИМОСТИ И ИНИЦИАЛИЗАЦИЯ
    public int getServerId()
    {
        return server.id();
    }

    public void setDependencies(ServerResult server, Database database, MapController mapController)
    {
        this.server = server;
        this.database = database;
        this.mapController = mapController;
    }

    @FXML
    public void initialize()
    {
        // Привязка обработчиков нажатий
        closeButton.setOnAction(e -> close());
        deleteButton.setOnAction(e -> onDelete());
        statusSwitch.setOnAction(e -> onSwitchToggled());
        diagnosticButton.setOnAction(e -> onDiagnosticClick());
    }

    // ОТКРЫТИЕ И ЗАКРЫТИЕ МОДАЛКИ
    public void show()
    {
        try
        {
            // Открываем модалку и передаем контроллер
            FXMLLoader loader = new FXMLLoader(getClass().getResource(
                "/ru/miet/activitycontroller/serverdetails_scene.fxml"));

            loader.setController(this);
            Parent root = loader.load();

            // Показываем название и статус
            titleLabel.setText("Сервис: " + server.name());
            statusLabel.setText("Текущий статус: " + UiUtilities.getStatusText(server.status()));

            // Показываем свич контроля при необходимости
            boolean hasHardwareTag = false;
            try
            {
                hasHardwareTag = database.hasTag(server.id(), SystemTag.HARDWARE_ANALYTICS);
            }
            catch (Exception e)
            {
                System.err.println("Ошибка проверки тега HARDWARE_ANALYTICS: " + e.getMessage());
            }
            boolean showSwitch = hasHardwareTag && (server.status() == ServerStatus.ERROR || server.status() == ServerStatus.CONTROL);
            switchBox.setVisible(showSwitch);
            switchBox.setManaged(showSwitch);

            if (showSwitch)
            {
                statusSwitch.setSelected(server.status() == ServerStatus.CONTROL);
                UiUtilities.applySwitchStyle(statusSwitch, server.status() == ServerStatus.CONTROL ? ServerStatus.CONTROL : ServerStatus.ERROR);
            }

            // Показываем заметки, если они есть
            if (server.notes() != null && !server.notes().trim().isEmpty())
            {
                notesBox.setVisible(true);
                notesBox.setManaged(true);
                notesArea.setText(server.notes());
            }
            else
            {
                notesBox.setVisible(false);
                notesBox.setManaged(false);
            }

            // Задаем параметры и заполняем сцену
            double width = LayoutScale.scaled(420.0);
            double height = LayoutScale.scaled(540.0);

            stage = new Stage();
            stage.initModality(Modality.APPLICATION_MODAL);
            stage.setTitle("Информация о сервисе");
            stage.setResizable(false);
            Scene scene = new Scene(root, width, height);
            ThemeManager.applyToScene(scene);
            stage.setScene(scene);
            stage.showAndWait();
        }
        catch(Exception e)
        {
            Viewer.showErrorAlert("Ошибка", "Не удалось открыть информацию о сервисе:\n" + e.getMessage());
        }
    }

    public void close()
    {
        if (stage != null)
        {
            stage.close();
        } 
    }
    
    // ОБНОВЛЕНИЕ ИНТЕРФЕЙСА
    public void update(ServerResult fresh)
    {
        if (fresh.status() != this.server.status())
        {
            this.server = fresh;
            statusLabel.setText("Текущий статус: " + UiUtilities.getStatusText(fresh.status()));

            boolean hasHardwareTag = false;
            try
            {
                hasHardwareTag = database.hasTag(fresh.id(), SystemTag.HARDWARE_ANALYTICS);
            }
            catch (Exception ignored) {}

            boolean showSwitch = hasHardwareTag && (fresh.status() == ServerStatus.ERROR || fresh.status() == ServerStatus.CONTROL);
            switchBox.setVisible(showSwitch);
            switchBox.setManaged(showSwitch);

            if (statusSwitch != null && statusSwitch.isVisible())
            {
                statusSwitch.setSelected(fresh.status() == ServerStatus.CONTROL);
                UiUtilities.applySwitchStyle(statusSwitch, fresh.status());
            }
        }
    }

    // ОБРАБОТЧИКИ КНОПОК И СВИЧА
    private void onSwitchToggled()
    {
        ServerStatus target = statusSwitch.isSelected() ? ServerStatus.CONTROL : ServerStatus.ERROR;

        try
        {
            database.updateServerStatus(server.id(), target);
            this.server = new ServerResult(server.id(), server.name(), server.latitude(), server.longitude(), target, server.address(), server.notes());
            statusLabel.setText("Текущий статус: " + UiUtilities.getStatusText(server.status()));
            UiUtilities.applySwitchStyle(statusSwitch, target);
            mapController.applyStatusToUi(server.id(), target);
        }
        catch(Exception e)
        {
            Viewer.showErrorAlert("Ошибка изменения статуса", e.getMessage());
            statusSwitch.setSelected(server.status() == ServerStatus.CONTROL);
            statusLabel.setText("Текущий статус: " + UiUtilities.getStatusText(server.status()));
            UiUtilities.applySwitchStyle(statusSwitch, server.status()); 
        }
    }

    private void onDelete()
    {
        javafx.scene.control.Alert confirm = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Удаление сервиса");
        confirm.setHeaderText("Удалить сервис «" + server.name() + "»?");
        confirm.setContentText("Сервис и вся его история проверок будут безвозвратно удалены.");

        var result = confirm.showAndWait();
        if (result.isPresent() && result.get() == javafx.scene.control.ButtonType.OK)
        {
            try
            {
                database.removeServer(server.id());
                mapController.onServerDeleted(server.id());
                close();
            }
            catch(Exception e)
            {
                Viewer.showErrorAlert("Ошибка удаления", e.getMessage());
            }
        }
    }

    private void onDiagnosticClick()
    {
        diagnosticButton.setDisable(true);
        diagnosticButton.setText("Диагностика...");

        // Создаем новый Task, который пингует выбранный сервер
        Task<PingResult> task = new Task<>()
        {
            @Override
            protected PingResult call()
            {
                return Pinger.runPing(server.address());
            }
        };

        // Если все сработало корректно - открываем модалку с диагностикой
        task.setOnSucceeded(e -> {
            diagnosticButton.setDisable(false);
            diagnosticButton.setText("Провести диагностику");

            PingResult result = task.getValue();
            
            if (result != null)
            {
                showPingResultWindow(result.toString());
            }
            else
            {
                Viewer.showErrorAlert("Ошибка", "Не удается провести диагностику (нет ответа)");
            }
        });

        // Если диагностика не приходит - показываем ошибку
        task.setOnFailed(e -> {
            diagnosticButton.setDisable(false);
            diagnosticButton.setText("Провести диагностику");
            Viewer.showErrorAlert("Ошибка", "Ошибка при выполнении диагностики");
        });

        // Запускаем поток
        new Thread(task).start();
    }

    // МОДАЛКА ДИАГНОСТИКИ
    private void showPingResultWindow(String pingText)
    {
        // Открываем модалку
        Stage diagnosticStage = new Stage();
        diagnosticStage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        diagnosticStage.setTitle("Результат пинга");
        diagnosticStage.setResizable(false);

        // Задаем размер
        double targetWidth = LayoutScale.scaled(420.0);
        double targetHeight = LayoutScale.scaled(540.0);

        // Создаем контейнер
        VBox layout = new VBox(LayoutScale.scaled(15));
        layout.getStyleClass().add("card-panel");
        layout.setAlignment(javafx.geometry.Pos.TOP_LEFT);

        // Текст результата диагностики
        Label pingLabel = new Label(pingText);
        pingLabel.getStyleClass().add("ping-console");
        pingLabel.setWrapText(true);
        pingLabel.setMaxWidth(Double.MAX_VALUE);

        Region spacer = new Region();
        VBox.setVgrow(spacer, javafx.scene.layout.Priority.ALWAYS);

        // Кнопка выхода
        Button goBackButton = new Button("Ок");
        goBackButton.getStyleClass().add("btn-secondary");
        goBackButton.setMaxWidth(Double.MAX_VALUE);
        goBackButton.setOnAction(e -> diagnosticStage.close());

        // Заполняем сцену и показываем
        layout.getChildren().addAll(pingLabel, spacer, goBackButton);
        Scene scene = new Scene(layout, targetWidth, targetHeight);
        ThemeManager.applyToScene(scene);
        diagnosticStage.setScene(scene);
        diagnosticStage.showAndWait();
    }
}
