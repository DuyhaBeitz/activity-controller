package ru.miet.activitycontroller.ui;

// Импорты
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;
import ru.miet.activitycontroller.core.AppSettings;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.ServerStatus;
import ru.miet.activitycontroller.core.Service;
import ru.miet.activitycontroller.core.SystemTag;
import ru.miet.activitycontroller.core.Database.ServerResult;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Worker;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Button;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MapController
{
    // FXML поля
    @FXML private WebView mapWebView;
    @FXML private VBox sidePanel;
    @FXML private VBox serversContainer;
    @FXML private Label mainLabel;
    @FXML private Button addServiceButton;
    @FXML private Button showAllServersButton;
    @FXML private Button openSettingsButton;

    // Да
    private WebEngine webEngine;
    private Database database;

    // Контроллеры
    private AddServiceController activeDialogController;
    private ServerDetailsController openDetailsController;
    private AllServersController allServersController;

    // Коллекции для хранения серверов и строк
    private final ObservableList<ServerResult> masterServers = FXCollections.observableArrayList();
    private final Map<Integer, ServerRowView> serverRowsById = new HashMap<>();
    private final Map<Integer, ServerResult> serversById = new HashMap<>();

    // Поля для фоновых процессов
    private ScheduledExecutorService monitoringScheduler;
    private PauseTransition resizeDebounce;

    // Флаги
    private boolean returnToListAfterMapClick = false;


    //  ГЕТТЕРЫ / СЕТТЕРЫ / ДОСТУП К ДАННЫМ
    public WebEngine getWebEngine()
    {
        return this.webEngine;
    }

    public Database getDatabase()
    {
        return database;
    }

    public ObservableList<ServerResult> getMasterServers()
    {
        return masterServers;
    }

    public void setAllServersController(AllServersController controller)
    {
        this.allServersController = controller;
    }


    /* == МЕТОДЫ ==
    1. Инициализация
    2. Загрузка данных из БД
    3. Навигация между страницами
    4. Добавление и обновление сервиса
    5. Добавление / Обновление маркеров
    6. Боковая панель и модалка информации
    7. Мониторинг
    8. Обновление интерфейса
    9. Настройки
    */

    // 1. ИНИЦИАЛИЗАЦИЯ
    @FXML
    public void initialize()
    {
        // Подключаемся к базе данных
        try
        {
            database = new Database();
        }
        catch (SQLException e)
        {
            System.err.println("Не удалось подключиться к базе данных: " + e.getMessage());
            Viewer.showErrorAlert("Ошибка подключения", 
                "Не удалось подключиться к базе данных:\n" + e.getMessage() +
                "\n\nПриложение будет закрыто."
            );
            Platform.runLater(() -> {
                Stage stage = (Stage) mapWebView.getScene().getWindow();
                stage.close();
            });
            return;
        }

        // Привязка к WebView и загрузка html
        webEngine = mapWebView.getEngine();
        java.net.URL htmlUrl = getClass().getResource("/ru/miet/activitycontroller/map/worldmap.html");
        if (htmlUrl != null)
        {
            webEngine.load(htmlUrl.toExternalForm());
        }
        else
        {
            System.err.println("Критическая ошибка: Не удалось найти worldmap.html в ресурсах!");
        }

        // Регистрация в ThemeManager
        ThemeManager.registerMapController(this);

        // Слушатель загрузки (javaApp, тема, загрузка серверов, мониторинг)
        webEngine.getLoadWorker().stateProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue == javafx.concurrent.Worker.State.SUCCEEDED)
            {
                JSObject window = (JSObject) webEngine.executeScript("window");
                window.setMember("javaApp", this);
                webEngine.executeScript("window.deviceScreenScale = " + LayoutScale.getScreenScale() + ";");
                updateMapTheme(ThemeManager.isDarkTheme());
                loadServersFromDatabase();
                startAutoMonitoring();
            }
        });

        // Debounce для изменения размера карты
        resizeDebounce = new PauseTransition(Duration.millis(150));
        resizeDebounce.setOnFinished(e -> {
            if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
            {
                webEngine.executeScript("if(typeof map !== 'undefined') { map.invalidateSize(); }");
            }
        });

        // Слушатели для ширины и высоты карты при отклике Debounce
        mapWebView.widthProperty().addListener((obs, oldW, newW) -> resizeDebounce.playFromStart());
        mapWebView.heightProperty().addListener((obs, oldH, newH) -> resizeDebounce.playFromStart());

        // Масштабирование обьектов на экране
        if (mapWebView != null)
        {
            javafx.application.Platform.runLater(() -> {
                if (sidePanel != null)
                {
                    sidePanel.setMinWidth(LayoutScale.scaled(320.0));
                    sidePanel.setSpacing(LayoutScale.scaled(15.0));
                    sidePanel.setPadding(new Insets(LayoutScale.scaled(20.0)));
                }
                if (serversContainer != null)
                {
                    serversContainer.setSpacing(LayoutScale.scaled(10.0));
                }
            });
        }
    }

    // 2. ЗАГРУЗКА ДАННЫХ ИЗ БД И УПРАВЛЕНИЕ ХРАНЕНИЕМ
    private void loadServersFromDatabase()
    {
        if (database == null)
        {
            javafx.application.Platform.runLater(() -> {
                mainLabel.setText("НЕТ ПОДКЛЮЧЕНИЯ К БД");
                mainLabel.getStyleClass().setAll("title-error");
            });
            return;
        }

        try
        {
            List<Database.ServerResult> servers = database.getServers();
            masterServers.setAll(servers);
            System.out.println("Загружено серверов из БД: " + servers.size());
            addMarkersToMap(servers);
        }
        catch (SQLException e)
        {
            System.err.println("Ошибка при загрузке данных из БД на карту: " + e.getMessage());
        }
    }

    private void upsertServerInMasterList(ServerResult updated)
    {
        for (int i = 0; i < masterServers.size(); i++)
        {
            if (masterServers.get(i).id() == updated.id())
            {
                masterServers.set(i, updated);
                return;
            }
        }
        masterServers.add(updated);
    }

    // 3. НАВИГАЦИЯ МЕЖДУ СТРАНИЦАМИ
    @FXML
    private void onShowAllServersClick()
    {
        showAllServersView();
    }

    public void showAllServersView()
    {
        if (allServersController == null) return;
        
        mapWebView.getParent().setVisible(false);
        
        allServersController.getRoot().setVisible(true);
    }

    public void showMapView()
    {
        if (allServersController == null) return;
        
        allServersController.getRoot().setVisible(false);
        
        mapWebView.getParent().setVisible(true);
        
        javafx.application.Platform.runLater(() -> {
            if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED) {
                webEngine.executeScript("if(typeof map !== 'undefined') { map.invalidateSize(); }");
            }
        });
    }

    // 4. ДОБАВЛЕНИЕ И ОБНОВЛЕНИЕ СЕРВИСА
    @FXML 
    public void onAddServiceButton()
    {
        openAddServiceDialog(false); // С карты
    }

    public void onAddServiceFromList()
    {
        openAddServiceDialog(true); // Со списка
    }

    private void openAddServiceDialog(boolean fromList)
    {
        try
        {
            // Загружаем модалку и ее контроллер
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/addservice_scene.fxml"));
            Parent root = loader.load();

            AddServiceController controller = loader.getController();
            this.activeDialogController = controller;
            controller.setDependencies(database, this);
            controller.setOpenedFromList(fromList);

            Stage modalStage = new Stage();
            modalStage.initModality(Modality.APPLICATION_MODAL);
            modalStage.setTitle("Добавление нового сервиса");
            modalStage.setResizable(false);

            double dynamicWidth = LayoutScale.scaled(500.0);
            double dynamicHeight = LayoutScale.scaled(700.0);

            Scene dialogScene = new Scene(root, dynamicWidth, dynamicHeight);
            ThemeManager.applyToScene(dialogScene);
            modalStage.setScene(dialogScene);
            modalStage.showAndWait();
        }
        catch (Exception e)
        {
            System.err.println("Не удалось открыть модальное окно добавления: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public void onEditServiceFromList(ServerResult server)
    {
        try
        {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/addservice_scene.fxml"));
            Parent root = loader.load();

            AddServiceController controller = loader.getController();
            this.activeDialogController = controller;
            controller.setDependencies(database, this);
            controller.setOpenedFromList(true);
            controller.setEditingServer(server);

            Stage modalStage = new Stage();
            modalStage.initModality(Modality.APPLICATION_MODAL);
            modalStage.setTitle("Редактирование сервиса");
            modalStage.setResizable(false);

            Scene dialogScene = new Scene(root, LayoutScale.scaled(500.0), LayoutScale.scaled(700.0));
            ThemeManager.applyToScene(dialogScene);
            modalStage.setScene(dialogScene);
            modalStage.showAndWait();
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка", "Не удалось открыть окно редактирования:\n" + e.getMessage());
        }
    }
    
    public void onServerUpdated(ServerResult updated, boolean showOnMap)
    {
        serversById.put(updated.id(), updated);
        upsertServerInMasterList(updated);

        // Обновляем название в строке боковой панели, если она там есть
        ServerRowView rowView = serverRowsById.get(updated.id());
        if (rowView != null)
        {
            rowView.nameLabel.setText(updated.name());
            UiUtilities.updateCircleColor(rowView.statusIndicator, updated.status());
            rowView.currentStatus = updated.status();
        }

        // Пересоздаём маркер на карте (так как могли измениться координаты, имя или флаг showOnMap)
        if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
        {
            webEngine.executeScript(String.format(
                "if(markersMap[%d]) { markerClusterGroup.removeLayer(markersMap[%d]); delete markersMap[%d]; }",
                updated.id(), updated.id(), updated.id()
            ));
        }
        updateServerMapVisibility(updated, showOnMap);

        // Обновляем правую панель на второй странице
        if (allServersController != null)
        {
            allServersController.onServerEdited(updated);
        }
    }

    // Выбор точки на карте
    public void prepareForMapSelection(boolean fromList)
    {
        this.returnToListAfterMapClick = fromList;
        
        if (fromList)
        {
            showMapView(); 
        }
        
        if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
        {
            webEngine.executeScript("enableMapClickSelection()");
        }
    }

    public void onCoordinatesSelected(double lat, double lng)
    {
        Platform.runLater(() -> {
            if (activeDialogController != null)
            {
                activeDialogController.populateCoordinates(lat, lng);
            }

            // Если до этого переходили на карту со второй страницы - возвращаемся обратно
            if (returnToListAfterMapClick)
            {
                returnToListAfterMapClick = false;
                showAllServersView();
            }
        });
    }

    // 5. ДОБАВЛЕНИЕ / ОБНОВЛЕНИЕ МАРКЕРОВ
    private void addMarkersToMap(List<Database.ServerResult> servers)
    {
        for (Database.ServerResult server : servers)
        {
            try
            {
                boolean showOnMap = database.hasTag(server.id(), SystemTag.SHOW_ON_MAP)
                    && AddServiceController.hasValidCoordinates(server.latitude(), server.longitude());

                String jsCommand = String.format(java.util.Locale.US,
                    "addServiceMarker(%d, %.6f, %.6f, '%s', '%s', '%s', '%s')",
                    server.id(),
                    server.latitude(),
                    server.longitude(),
                    UiUtilities.escapeJs(server.name()),
                    UiUtilities.escapeJs(server.status().name()),
                    UiUtilities.escapeJs(server.address()),
                    UiUtilities.escapeJs(server.notes())
                );

                javafx.application.Platform.runLater(() -> {
                    if (showOnMap)
                    {
                        webEngine.executeScript("if (typeof addServiceMarker === 'function') { " + jsCommand + "; }");
                        createServerRow(server);
                    }
                    serversById.put(server.id(), server);
                });
            }
            catch (SQLException e)
            {
                System.err.println("Ошибка при загрузке данных из БД на карту: " + e.getMessage());
            }
        }
    }

    public void addNewMarkerDirectly(int id, float lat, float lng, String name, String status, String address, String notes, boolean showOnMap)
    {
        boolean canShowOnMap = showOnMap && AddServiceController.hasValidCoordinates(lat, lng);
        if (canShowOnMap && webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
        {
            String jsCommand = String.format(java.util.Locale.US,
            "addServiceMarker(%d, %.6f, %.6f, '%s', '%s', '%s', '%s')",
            id,
            lat,
            lng,
            UiUtilities.escapeJs(name),
            UiUtilities.escapeJs(status),
            UiUtilities.escapeJs(address),
            UiUtilities.escapeJs(notes));

            webEngine.executeScript("if (typeof addServiceMarker === 'function') { " + jsCommand + "; }");
        }

        javafx.application.Platform.runLater(() -> {
            try
            {
                ServerResult server = new ServerResult(id, name, lat, lng, ServerStatus.valueOf(status), address, notes);
                if (canShowOnMap)
                {
                    createServerRow(server);
                }
                serversById.put(id, server);
                masterServers.add(server);
            }
            catch(Exception e)
            {
                Viewer.showErrorAlert("Ошибка", "Критическая ошибка при добавлении сервиса, попробуйте снова");
            }
        });
    }

    public void onServerDeleted(int id)
    {
        if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
        {
            webEngine.executeScript(String.format(
                "if(markersMap[%d]) { markerClusterGroup.removeLayer(markersMap[%d]); delete markersMap[%d]; }",
            id, id, id));
        }
        
        ServerRowView rowView = serverRowsById.remove(id);
        if (rowView != null)
        {
            serversContainer.getChildren().remove(rowView.container);
        }

        serversById.remove(id);
        masterServers.removeIf(s -> s.id() == id);

        if (openDetailsController != null && openDetailsController.getServerId() == id)
        {
            openDetailsController.close();
            openDetailsController = null;
        }
    }

    // 6. БОКОВАЯ ПАНЕЛЬ И МОДАЛКА ИНФОРМАЦИИ
    private void createServerRow(ServerResult server)
    {
        // Создаем контейнер
        HBox serverRow = new HBox(8);
        serverRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        serverRow.getStyleClass().add("server-row");
        serverRow.setMaxWidth(Double.MAX_VALUE);

        // Создаем кружок
        int radius = (int) LayoutScale.scaled(6);
        javafx.scene.shape.Circle statusIndicator = new javafx.scene.shape.Circle(radius);
        UiUtilities.updateCircleColor(statusIndicator, server.status());

        // Создаем текст с названием
        Label nameLabel = new Label(server.name());
        nameLabel.getStyleClass().add("server-row-name");
        HBox.setHgrow(nameLabel, javafx.scene.layout.Priority.ALWAYS);
        nameLabel.setMaxWidth(Double.MAX_VALUE);

        // Кнопка информации
        Button detailsButton = new Button("Подробнее");
        detailsButton.getStyleClass().addAll("btn-secondary", "btn-small");
        detailsButton.setOnAction(e -> {
            ServerResult currentServer = serversById.get(server.id());
            if (currentServer == null) return;

            // Открываем модалку информации
            openDetailsController = new ServerDetailsController();
            openDetailsController.setDependencies(currentServer, database, this);
            openDetailsController.show();
            openDetailsController = null;
        });

        serverRow.getChildren().addAll(statusIndicator, nameLabel, detailsButton);
        serversContainer.getChildren().add(serverRow);

        // Создаем обьект строки и сохраняем в списке
        ServerRowView view = new ServerRowView(serverRow, statusIndicator, nameLabel, detailsButton, server.status());
        serverRowsById.put(server.id(), view);
    }

    public void openDiagnostic(int id)
    {
        ServerResult server = serversById.get(id);
        if (server == null)
        {
            Viewer.showErrorAlert("Ошибка", "Не удается открыть информацию о сервисе");
            return;
        }
        
        openDetailsController = new ServerDetailsController();
        openDetailsController.setDependencies(server, database, this);
        openDetailsController.show();
        openDetailsController = null;
    }

    // 7. МОНИТОРИНГ
    public void startAutoMonitoring()
    {
        if (database == null)
        {
            System.out.println("Мониторинг не запущен. База данных не подключена");
            return;
        }

        // Запускаем фоновый процесс, если он не запущен
        if (monitoringScheduler != null && !monitoringScheduler.isShutdown())
        {
            monitoringScheduler.shutdown();
        }

        monitoringScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            return thread;
        });

        // Обновляем базу данных каждые сколько-то секунд
        int intervalSec = Math.max(1, AppSettings.getPollingIntervalSec());
        monitoringScheduler.scheduleWithFixedDelay(() -> {
            try
            {
                Service.update(this.database);
                Platform.runLater(this::refreshAllUiComponents);
            }
            catch(Exception e)
            {
                System.err.println("Ошибка при фоновом опросе серверов: " + e.getMessage());
            }
        }, 0, intervalSec, TimeUnit.SECONDS);
    }

    public void shutdownMonitoring()
    {
        if (resizeDebounce != null)
        {
            resizeDebounce.stop();
        }

        if (monitoringScheduler != null && !monitoringScheduler.isShutdown())
        {
            monitoringScheduler.shutdown();
        }

        if (allServersController != null)
        {
            allServersController.stopLiveAxisTicker();
        }

        try
        {
            if (monitoringScheduler != null)
            {
                if (!monitoringScheduler.awaitTermination(2, TimeUnit.SECONDS))
                {
                    monitoringScheduler.shutdownNow();
                }
            }

            if (database != null)
            {
                database.close();
            }
        }
        catch(Exception e)
        {
            monitoringScheduler.shutdownNow();
        }
    }

    // 8. ОБНОВЛЕНИЕ ИНТЕРФЕЙСА
    public void applyStatusToUi(int id, ServerStatus status)
    {
        // Обновление маркера
        if (webEngine.getLoadWorker().getState() == javafx.concurrent.Worker.State.SUCCEEDED)
        {
            webEngine.executeScript(String.format(
                "if (typeof updateServiceMarkerStatus === 'function') { updateServiceMarkerStatus(%d, '%s'); }", 
                id, status.name()
            ));
        }

        // Обновляем строку
        ServerRowView rowView = serverRowsById.get(id);
        if (rowView != null && rowView.currentStatus != status)
        {
            UiUtilities.updateCircleColor(rowView.statusIndicator, status);
            rowView.currentStatus = status;
        }

        // Обновляем статус и сохраняем
        ServerResult current = serversById.get(id);
        if (current != null && current.status() != status)
        {
            ServerResult updatedServer = new ServerResult(current.id(), current.name(), current.latitude(), current.longitude(), status, current.address(), current.notes());
            serversById.put(id, updatedServer);
            upsertServerInMasterList(updatedServer);
        }
    }

    public void updateStatusInUiWithRunLater(int id, ServerStatus status)
    {
        Platform.runLater(() -> applyStatusToUi(id, status));
    }

    private void refreshAllUiComponents()
    {
        if (database == null) return;

        try
        {
            // Получаем новые статусы из БД
            List<ServerResult> updatedServers = database.getServers();
            Map<Integer, ServerResult> freshById = new HashMap<>();
            for (ServerResult s : updatedServers) freshById.put(s.id(), s);

            // Удаляем из интерфейса, если удалился из БД
            serverRowsById.entrySet().removeIf(entry -> {
                int id = entry.getKey();
                if (!freshById.containsKey(id))
                {
                    serversContainer.getChildren().remove(entry.getValue().container);
                    if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
                    {
                        webEngine.executeScript(String.format("if(markersMap[%d]) { markerClusterGroup.removeLayer(markersMap[%d]); delete markersMap[%d]; }", id, id, id));
                    }
                    return true;
                }
                return false;
            });

            for (ServerResult fresh : updatedServers)
            {
                boolean isNewServer = !serversById.containsKey(fresh.id());
                ServerRowView rowView = serverRowsById.get(fresh.id());

                if (isNewServer)
                {
                    boolean showOnMap = database.hasTag(fresh.id(), SystemTag.SHOW_ON_MAP)
                        && AddServiceController.hasValidCoordinates(fresh.latitude(), fresh.longitude());

                    if (showOnMap)
                    {
                        createServerRow(fresh);
                        if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
                        {
                            String js = String.format(java.util.Locale.US, "addServiceMarker(%d, %.6f, %.6f, '%s', '%s', '%s', '%s')",
                                fresh.id(), fresh.latitude(), fresh.longitude(), UiUtilities.escapeJs(fresh.name()), fresh.status().name(), UiUtilities.escapeJs(fresh.address()), UiUtilities.escapeJs(fresh.notes()));
                            webEngine.executeScript(js);
                        }
                    }
                }
                else if (rowView != null && rowView.currentStatus != fresh.status())
                {
                    applyStatusToUi(fresh.id(), fresh.status());
                }
            }

            // Перезаписываем сервера
            serversById.clear();
            serversById.putAll(freshById);

            // Обновляем интерфейс модалки информации, если она открыта
            if (openDetailsController != null)
            {
                ServerResult currentForModal = freshById.get(openDetailsController.getServerId());
                if (currentForModal != null)
                {
                    openDetailsController.update(currentForModal);
                }
                else
                {
                    openDetailsController.close();
                }
            }

            masterServers.setAll(updatedServers);
            // System.out.println("Информация о серверах обновлена!");
        }
        catch(Exception e)
        {
            System.out.println("Ошибка обновления интерфейса");
        }
    }
    
    public void updateServerMapVisibility(ServerResult server, boolean showOnMap)
    {
        if (showOnMap)
        {
            if (!AddServiceController.hasValidCoordinates(server.latitude(), server.longitude())) return;

            if (!serverRowsById.containsKey(server.id()))
            {
                createServerRow(server);
            }
            if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
            {
                String jsCommand = String.format(java.util.Locale.US,
                    "if(!markersMap[%d]) { addServiceMarker(%d, %.6f, %.6f, '%s', '%s', '%s', '%s'); }",
                    server.id(), server.id(), server.latitude(), server.longitude(),
                    UiUtilities.escapeJs(server.name()), UiUtilities.escapeJs(server.status().name()),
                    UiUtilities.escapeJs(server.address()), UiUtilities.escapeJs(server.notes())
                );
                webEngine.executeScript(jsCommand);
            }
        }
        else
        {
            ServerRowView rowView = serverRowsById.remove(server.id());
            if (rowView != null)
            {
                serversContainer.getChildren().remove(rowView.container);
            }
            if (webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
            {
                webEngine.executeScript(String.format(
                    "if(markersMap[%d]) { markerClusterGroup.removeLayer(markersMap[%d]); delete markersMap[%d]; }",
                    server.id(), server.id(), server.id()
                ));
            }
        }
    }
    
    // Смена темы
    public void updateMapTheme(boolean isDark)
    {
        if (webEngine != null && webEngine.getLoadWorker().getState() == Worker.State.SUCCEEDED)
        {
            webEngine.executeScript("if (typeof setDarkTheme === 'function') { setDarkTheme(" + isDark + "); }");
        }
    }

    // 9. НАСТРОЙКИ И ОТЧЕТ
    @FXML private void onOpenSettingsButton()
    {
        try
        {
            // Открываем модалку
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/settings_scene.fxml"));
            Parent root = loader.load();
            SettingsController controller = loader.getController();
            controller.setDependencies(this.database);

            Stage modalStage = new Stage();
            modalStage.initModality(Modality.APPLICATION_MODAL);
            modalStage.setTitle("Настройки");
            modalStage.setResizable(false);

            // Если закрыли окно на крестик без нажатия "Сохранить" — откатываем тему
            modalStage.setOnCloseRequest(e -> controller.restoreIfCancelled());

            Scene scene = new Scene(root, LayoutScale.scaled(480.0), LayoutScale.scaled(640.0));
            ThemeManager.applyToScene(scene);
            modalStage.setScene(scene);
            int oldInterval = AppSettings.getPollingIntervalSec();
            modalStage.showAndWait();
            if (AppSettings.getPollingIntervalSec() != oldInterval)
            {
                startAutoMonitoring();
            }
            if (allServersController != null)
            {
                allServersController.applyConfiguredChartRanges();
                allServersController.updateWarningThresholdLine();
            }
            if (controller.areTagsModified() && allServersController != null)
            {
                allServersController.onTagsUpdatedFromSettings();
            }
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка", "Не удалось открыть настройки:\n" + e.getMessage());
        }
    }

    public void openReportBuilderDialog(ServerResult server)
    {
        try
        {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ru/miet/activitycontroller/report_builder_scene.fxml"));
            Parent root = loader.load();

            ReportBuilderController controller = loader.getController();
            controller.setDependencies(server, this.database);

            Stage modalStage = new Stage();
            modalStage.initModality(Modality.APPLICATION_MODAL);
            modalStage.setTitle("Формирование отчёта — " + server.name());
            modalStage.setResizable(false);

            Scene scene = new Scene(root, LayoutScale.scaled(620.0), LayoutScale.scaled(740.0));
            ThemeManager.applyToScene(scene);
            modalStage.setScene(scene);
            modalStage.showAndWait();
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка", "Не удалось открыть конструктор отчёта:\n" + e.getMessage());
        }
    }
}
