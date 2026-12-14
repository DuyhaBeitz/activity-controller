package ru.miet.activitycontroller.ui;

// Импорты
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.CheckBox;
import javafx.scene.control.CustomMenuItem;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.util.StringConverter;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import ru.miet.activitycontroller.core.Database.ServerResult;
import ru.miet.activitycontroller.core.AppSettings;
import ru.miet.activitycontroller.core.ChartRange;
import ru.miet.activitycontroller.core.PingHistory;
import ru.miet.activitycontroller.core.HardwareHistory;
import ru.miet.activitycontroller.core.ServerStatus;
import ru.miet.activitycontroller.core.SystemTag;
import javafx.scene.control.SeparatorMenuItem;
import ru.miet.activitycontroller.core.Database.Tag;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.chart.XYChart;
import javafx.util.Duration;
import javafx.scene.shape.Line;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.animation.PauseTransition;

public class AllServersController
{
    // FXML поля
    @FXML private BorderPane rootPane;
    @FXML private Button backButton;
    @FXML private Button addButton;
    @FXML private TextField searchField;
    @FXML private VBox serversContainer;
    @FXML private MenuButton sortButton;
    @FXML private MenuButton filterButton;
    @FXML private Label mainLabel;
    @FXML private Label totalCountLabel;
    @FXML private Label okCountLabel;
    @FXML private Label warningCountLabel;
    @FXML private Label errorCountLabel;
    @FXML private Label controlCountLabel;

    @FXML private MenuItem sortByStatusItem;
    @FXML private MenuItem sortByResponseItem;
    @FXML private MenuItem sortByNameItem;
    @FXML private MenuItem sortByDateItem;
    @FXML private MenuItem sortSmartItem;
    @FXML private MenuItem sortByStabilityItem;
    @FXML private Button reverseSortButton;

    @FXML private ScrollPane detailsScrollPane;
    @FXML private VBox detailsPanel;
    @FXML private Label detailsTitle;
    @FXML private Label detailsAddress;
    @FXML private Button toggleAddressVisibilityBtn;
    @FXML private Button copyAddressButton;
    @FXML private Label detailsStatus;
    @FXML private HBox detailsSwitchBox;
    @FXML private ToggleButton detailsStatusSwitch;
    @FXML private FlowPane detailsTagsFlowPane;
    @FXML private MenuButton addTagToServerBtn;
    @FXML private VBox notesBox;
    @FXML private Label notesLabel;
    @FXML private TextArea detailsNotes;
    @FXML private Button editServerButton;
    @FXML private Button deleteServerButton;

    // График
    @FXML private VBox chartSection;
    @FXML private ComboBox<PingMetric> metricComboBox;
    @FXML private ComboBox<String> yScaleComboBox;
    @FXML private ToggleButton rangeBtn1;
    @FXML private ToggleButton rangeBtn2;
    @FXML private ToggleButton rangeBtn3;
    @FXML private ToggleButton rangeBtn4;
    @FXML private Label avgStatLabel;
    @FXML private Label minStatLabel;
    @FXML private Label maxStatLabel;
    @FXML private Label uptimeStatLabel;
    @FXML private LineChart<Number, Number> activityChart;
    @FXML private NumberAxis xAxis;
    @FXML private NumberAxis yAxis;
    @FXML private Button liveModeBtn;
    @FXML private StackPane chartWrapper;

    // Остальные поля
    private MapController mapController;

    // Хранение данных
    private FilteredList<ServerResult> filteredServers;
    private SortedList<ServerResult> sortedServers;
    private final Map<Integer, ServerRowView> serverRowsById = new HashMap<>();
    private final Map<Integer, ServerResult> currentServers = new HashMap<>();
    private Integer selectedServerId = null;

    // Кэш тегов: serverId -> список тегов этого сервера
    private final Map<Integer, List<Tag>> serverTagsCache = new ConcurrentHashMap<>();
    // Выбранные в меню ID тегов для фильтрации (если пусто — показываем все)
    private final Set<Integer> selectedFilterTagIds = new HashSet<>();

    // Сортировка
    private enum SortMode
    {
        NONE,
        STATUS,
        RESPONSE_TIME,
        NAME,
        DATE_ADDED,
        SMART,
        STABILITY
    }

    private SortMode currentSortMode = SortMode.NONE;
    private boolean isSortReversed = false;
    private boolean isAddressRevealed = false;
    private boolean isResponseTimeSortActive = false;
    private boolean isStabilitySortActive = false;
    private final Map<Integer, Double> avgResponseCache = new ConcurrentHashMap<>();
    private final Map<Integer, Double> stabilityCache = new ConcurrentHashMap<>();

    // График
    private boolean isLiveFollow = true;
    private long currentWindowMillis = TimeUnit.MINUTES.toMillis(15); // По умолчанию 15 мин
    private double lastMouseX;
    private Timeline liveAxisTicker;
    private int tickerSecondsCounter = 0;
    private static final int MAX_CHART_POINTS = 400;

    private Line crosshairLine;
    private Circle hoverDot;
    private Label hoverLabel;
    private Line warningThresholdLine;
    private Label warningThresholdLabel;

    // ВСПОМОГАТЕЛЬНЫЙ КЛАСС СТАТИСТИКИ ДЛЯ ГРАФИКА
    private record ChartLoadResult(
        List<XYChart.Series<Number, Number>> seriesList,
        Double avg,
        Double min,
        Double max,
        Double uptime
    ) {}

    // Доступ к корню
    public Parent getRoot()
    {
        return rootPane;
    }


    /* МЕТОДЫ
    1. Инициализация и зависимости
    2. Сортировка
    3. Фильтрация по тегам
    4. Поиск и синхронизация списка
    5. Правая панель информации и тикер времени
    6. График: инициализация
    7. График: загрузка и обновление данных
    8. График: live-режим и окно
    9. Обновление визуала
    */

    // 1. ИНИЦИАЛИЗАЦИЯ И ЗАВИСИМОСТИ
    public void setDependencies(MapController mapController)
    {
        // Привязываемся к главному контроллеру
        this.mapController = mapController;

        // Получаем список серверов и наслаиваем на него фильтр и сортировку
        ObservableList<ServerResult> sharedList = mapController.getMasterServers();
        this.filteredServers = new FilteredList<>(sharedList, p -> true);
        this.sortedServers = new SortedList<>(filteredServers);

        detailsTagsFlowPane.setHgap(LayoutScale.scaled(6.0));
        detailsTagsFlowPane.setVgap(LayoutScale.scaled(6.0));

        // Слушатель изменения порядка при сортировке
        sortedServers.addListener((ListChangeListener<ServerResult>) change -> {
            syncRowsWithSortedList();
        });

        // Слушатель фильтрации и поиска
        searchField.textProperty().addListener((obs, oldText, newText) -> applyCombinedFilter());

        // Слушатель изменения при сортировке по времени
        sharedList.addListener((ListChangeListener<ServerResult>) change -> {
            reloadTagFilterMenu();
            if (isResponseTimeSortActive)
            {
                refreshResponseTimeCacheAsync();
            }
            if (isStabilitySortActive)
            {
                refreshStabilityCacheAsync();
            }
        });

        // Привязка обработчиков нажатий
        backButton.setOnAction(e -> mapController.showMapView());
        addButton.setOnAction(e -> mapController.onAddServiceFromList());
        reverseSortButton.setOnAction(e -> toggleSortDirection());
        editServerButton.setOnAction(e -> {
            if (selectedServerId != null)
            {
                ServerResult current = currentServers.get(selectedServerId);
                if (current != null)
                {
                    mapController.onEditServiceFromList(current);
                }
            }
        });
        deleteServerButton.setOnAction(e -> onDeleteSelectedServer());

        // Привязка обработчиков выбора сортировки
        sortByStatusItem.setOnAction(e -> selectSortMode(SortMode.STATUS, "По тяжести статуса"));
        sortByResponseItem.setOnAction(e -> selectSortMode(SortMode.RESPONSE_TIME, "По времени ответа"));
        sortByNameItem.setOnAction(e -> selectSortMode(SortMode.NAME, "По имени"));
        sortByDateItem.setOnAction(e -> selectSortMode(SortMode.DATE_ADDED, "По дате добавления"));
        sortSmartItem.setOnAction(e -> selectSortMode(SortMode.SMART, "Умная сортировка"));
        sortByStabilityItem.setOnAction(e -> selectSortMode(SortMode.STABILITY, "По стабильности"));

        // Первоначальная инициализация необходимых вещей
        syncRowsWithSortedList();
        initChartControls();
        reloadTagFilterMenu();
    }

    // 2. СОРТИРОВКА
    private void selectSortMode(SortMode mode, String buttonTitle)
    {
        // Устанавливаем новую выбранную сортировку
        currentSortMode = mode;
        // Сбрасываем реверс
        isSortReversed = false;
        reverseSortButton.setText("▼");
        // Меняем название на кнопке сортировки
        sortButton.setText(buttonTitle);

        isResponseTimeSortActive = (mode == SortMode.RESPONSE_TIME || mode == SortMode.SMART);
        isStabilitySortActive = (mode == SortMode.STABILITY);

        // Применяем сортировку
        applyCurrentSort();
    }

    private void toggleSortDirection()
    {
        if (currentSortMode == SortMode.NONE)
        {
            return;
        }

        // Меняем направление на кнопке
        isSortReversed = !isSortReversed;
        reverseSortButton.setText(isSortReversed ? "▲" : "▼");

        // Разворачиваем компаратор
        var current = sortedServers.getComparator();
        if (current != null)
        {
            sortedServers.setComparator(current.reversed());
        }
    }

    private void applyCurrentSort()
    {
        // Диспетчер активации необходимой сортировки
        switch (currentSortMode)
        {
            case STATUS -> activateStatusSort();
            case RESPONSE_TIME -> activateResponseTimeSort();
            case NAME -> activateNameSort();
            case DATE_ADDED -> activateDateAddedSort();
            case SMART -> activateSmartSort();
            case STABILITY -> activateStabilitySort();
            case NONE -> sortedServers.setComparator(null);
        }
    }

    private void activateStatusSort()
    {
        // Плохой статус -> хороший статус
        var comp = Comparator.comparingInt(this::getStatusWeight);
        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
    }

    private void activateResponseTimeSort()
    {
        // Медленные -> Быстрые
        isResponseTimeSortActive = true;

        var comp = Comparator.comparingDouble((ServerResult s) -> avgResponseCache.getOrDefault(s.id(), -1.0)).reversed();
        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
        refreshResponseTimeCacheAsync();
    }

    private void activateNameSort()
    {
        // По алфавиту
        var comp = Comparator.comparing(ServerResult::name, String.CASE_INSENSITIVE_ORDER);
        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
    }

    private void activateDateAddedSort()
    {
        // Новые -> Старые
        var comp = Comparator.comparingInt(ServerResult::id).reversed();
        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
    }

    private void activateSmartSort()
    {
        // Сначала по статусу
        // Потом внутри каждого статуса по времени ответа
        isResponseTimeSortActive = true;

        Comparator<ServerResult> comp = Comparator
            .comparingInt(this::getStatusWeight)
            .thenComparing(
                Comparator.comparingDouble((ServerResult s) -> avgResponseCache.getOrDefault(s.id(), -1.0)).reversed()
            );

        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
        refreshResponseTimeCacheAsync();
    }

    private void activateStabilitySort()
    {
        isStabilitySortActive = true;

        // По умолчанию (▼): сначала самые проблемные (низкий аптайм), серверы без истории (-1.0) — в самом низу
        Comparator<ServerResult> comp = Comparator.comparingDouble((ServerResult s) -> {
            double uptime = stabilityCache.getOrDefault(s.id(), -1.0);
            return uptime < 0 ? Double.MAX_VALUE : uptime;
        });

        sortedServers.setComparator(isSortReversed ? comp.reversed() : comp);
        refreshStabilityCacheAsync();
    }

    private int getStatusWeight(ServerResult server)
    {
        return switch (server.status())
        {
            case ERROR -> 1;
            case CONTROL -> 2;
            case WARNING -> 3;
            case OK -> 4;
        };
    }

    private void refreshResponseTimeCacheAsync()
    {
        // Берём копию списка серверов, чтобы безопасно читать в фоновом потоке
        List<ServerResult> snapshot = List.copyOf(mapController.getMasterServers());

        Task<Map<Integer, Double>> task = new Task<>()
        {
            @Override
            protected Map<Integer, Double> call() throws Exception
            {
                // Получаем новое среднее время и заполняем свежую мапу
                Map<Integer, Double> freshAverages = new HashMap<>();
                for (ServerResult s : snapshot)
                {
                    Double avg = PingHistory.AverageResponseTime(s.id(), 10);
                    freshAverages.put(s.id(), avg != null ? avg : -1.0);
                }
                return freshAverages;
            }
        };

        task.setOnSucceeded(e -> {
            // Очищаем текущий кэш и заполняем новыми значениями
            avgResponseCache.clear();
            avgResponseCache.putAll(task.getValue());

            // Принудительно заставляем SortedList пересчитать порядок по обновлённому кэшу
            if (isResponseTimeSortActive)
            {
                var currentComp = sortedServers.getComparator();
                sortedServers.setComparator(null);
                sortedServers.setComparator(currentComp);
            }
        });

        new Thread(task).start();
    }

    private void refreshStabilityCacheAsync()
    {
        List<ServerResult> snapshot = List.copyOf(mapController.getMasterServers());

        Task<Map<Integer, Double>> task = new Task<>()
        {
            @Override
            protected Map<Integer, Double> call() throws Exception
            {
                Map<Integer, Double> freshUptimes = new HashMap<>();
                for (ServerResult s : snapshot)
                {
                    Double uptime = PingHistory.Uptime(s.id(), 50);
                    freshUptimes.put(s.id(), uptime != null ? uptime : -1.0);
                }
                return freshUptimes;
            }
        };

        task.setOnSucceeded(e -> {
            stabilityCache.clear();
            stabilityCache.putAll(task.getValue());

            if (isStabilitySortActive)
            {
                var currentComp = sortedServers.getComparator();
                sortedServers.setComparator(null);
                sortedServers.setComparator(currentComp);
            }
        });

        new Thread(task).start();
    }

    // 3. ФИЛЬТРАЦИЯ ПО ТЕГАМ
    public void reloadTagFilterMenu()
    {
        if (mapController == null || mapController.getDatabase() == null) return;

        try
        {
            var db = mapController.getDatabase();

            // Обновляем кэш тегов для всех серверов
            serverTagsCache.clear();
            for (ServerResult server : mapController.getMasterServers())
            {
                serverTagsCache.put(server.id(), db.getTagsForServer(server.id()));
            }

            // Перестраиваем выпадающее меню filterButton
            List<Tag> allTags = db.getTags();
            filterButton.getItems().clear();

            // Убираем из выбранных фильтров теги, которых больше нет в БД
            Set<Integer> existingTagIds = new HashSet<>();
            for (Tag t : allTags) existingTagIds.add(t.id());
            selectedFilterTagIds.retainAll(existingTagIds);

            MenuItem resetItem = new MenuItem("Сбросить фильтры (Все)");
            resetItem.setOnAction(e -> {
                selectedFilterTagIds.clear();
                for (MenuItem item : filterButton.getItems())
                {
                    if (item instanceof CustomMenuItem customItem
                            && customItem.getContent() instanceof CheckBox cb)
                    {
                        cb.setSelected(false);
                    }
                }
                updateFilterButtonTitle();
                applyCombinedFilter();
            });

            filterButton.getItems().addAll(resetItem, new SeparatorMenuItem());

            for (Tag tag : allTags)
            {
                CheckBox checkBox = new CheckBox(tag.name());
                checkBox.setSelected(selectedFilterTagIds.contains(tag.id()));
                checkBox.getStyleClass().add("filter-check-box");

                // Второй параметр false (hideOnClick = false) запрещает закрывать меню при клике!
                CustomMenuItem customItem = new CustomMenuItem(checkBox, false);

                checkBox.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                    if (isSelected)
                    {
                        selectedFilterTagIds.add(tag.id());
                    }
                    else
                    {
                        selectedFilterTagIds.remove(tag.id());
                    }
                    updateFilterButtonTitle();
                    applyCombinedFilter();
                });

                filterButton.getItems().add(customItem);
            }

            updateFilterButtonTitle();
            applyCombinedFilter();
        }
        catch (Exception e)
        {
            System.err.println("Ошибка загрузки тегов для фильтра: " + e.getMessage());
        }
    }

    private void updateFilterButtonTitle()
    {
        if (selectedFilterTagIds.isEmpty())
        {
            filterButton.setText("Выбрать тег");
        }
        else
        {
            filterButton.setText("Теги (" + selectedFilterTagIds.size() + ")");
        }
    }

    public void onTagsUpdatedFromSettings()
    {
        reloadTagFilterMenu();
        if (selectedServerId != null)
        {
            ServerResult current = currentServers.get(selectedServerId);
            if (current != null)
            {
                refreshServerDetailsTags(current);
            }
        }
    }
    
    // 4. ПОИСК И СИНХРОНИЗАЦИЯ СПИСКА
    private void applyCombinedFilter()
    {
        String rawQuery = searchField.getText();
        String normalizedQuery = (rawQuery == null) ? "" : rawQuery.trim().toLowerCase();

        filteredServers.setPredicate(server -> {
            List<Tag> tags = serverTagsCache.getOrDefault(server.id(), List.of());

            // Проверка фильтра по тегам (если выбран хотя бы один тег)
            if (!selectedFilterTagIds.isEmpty())
            {
                Set<Integer> serverTagIds = new HashSet<>();
                for (Tag t : tags)
                {
                    serverTagIds.add(t.id());
                }
                if (!serverTagIds.containsAll(selectedFilterTagIds))
                {
                    return false;
                }
            }

            // Проверка живого поиска (по имени, адресу или названию тега)
            if (normalizedQuery.isEmpty())
            {
                return true;
            }

            boolean matchesName = server.name() != null
                    && server.name().toLowerCase().contains(normalizedQuery);
            boolean matchesAddress = server.address() != null
                    && server.address().toLowerCase().contains(normalizedQuery);
            boolean matchesTag = tags.stream()
                    .anyMatch(t -> t.name() != null && t.name().toLowerCase().contains(normalizedQuery));

            return matchesName || matchesAddress || matchesTag;
        });
    }

    private void syncRowsWithSortedList()
    {
        // Строки не пересоздаются каждый раз, а подтягиваются из кэша и преобразуются
        // Перезаполняем список серверов
        currentServers.clear();
        for (ServerResult s : mapController.getMasterServers())
        {
            currentServers.put(s.id(), s);
        }

        // Удаляем строки для исчезнувших серверов
        serverRowsById.keySet().removeIf(id -> !currentServers.containsKey(id));

        // Если выбранный сервер удален - скрываем правую панель
        if (selectedServerId != null && !currentServers.containsKey(selectedServerId))
        {
            selectedServerId = null;
            detailsScrollPane.setVisible(false);
            detailsScrollPane.setManaged(false);
        }

        // Перекладываем строки в сортированном порядке
        serversContainer.getChildren().clear();
        for (ServerResult server : sortedServers)
        {
            ServerRowView rowView = serverRowsById.computeIfAbsent(
                server.id(),
                id -> createServerRowView(server) // Создаем строку при первом появлении
            );

            // Если статус изменился - обновляем интерфейс
            if (rowView.currentStatus != server.status())
            {
                UiUtilities.updateCircleColor(rowView.statusIndicator, server.status());
                rowView.currentStatus = server.status();

                if (selectedServerId != null && selectedServerId == server.id())
                {
                    showServerDetails(server); // Обновляем правую панель
                }
            }

            // Добавляем строку в список
            serversContainer.getChildren().add(rowView.container);

            // Обновление визуала
            updateStatusSummaryCounts();
            updateSelectedRowHighlight();
        }
    }

    private ServerRowView createServerRowView(ServerResult server)
    {
        // Сохдаем контейнер
        HBox serverRow = new HBox(LayoutScale.scaled(8));
        serverRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        serverRow.getStyleClass().add("server-row");
        serverRow.setMaxWidth(Double.MAX_VALUE);

        // Делаем кружочек
        int radius = (int) LayoutScale.scaled(6);
        Circle statusIndicator = new Circle(radius);
        UiUtilities.updateCircleColor(statusIndicator, server.status());

        // Название
        Label nameLabel = new Label(server.name());
        nameLabel.getStyleClass().add("server-row-name");
        HBox.setHgrow(nameLabel, Priority.ALWAYS);
        nameLabel.setMaxWidth(Double.MAX_VALUE);

        // Собираем строку
        serverRow.getChildren().addAll(statusIndicator, nameLabel);

        // Вместо кнопки вся строка кликабельна
        serverRow.setOnMouseClicked(e -> {
            selectedServerId = server.id();
            updateSelectedRowHighlight();
            if (warningThresholdLine != null) warningThresholdLine.setVisible(false);
            if (warningThresholdLabel != null) warningThresholdLabel.setVisible(false);

            ServerResult current = currentServers.getOrDefault(server.id(), server);
            isAddressRevealed = false;
            showServerDetails(current);
            snapToLive();
            loadChartDataAsync();
        });

        // Возвращаем строку сервера
        return new ServerRowView(serverRow, statusIndicator, nameLabel, null, server.status());
    }

    // 5. ПРАВАЯ ПАНЕЛЬ ИНФОРМАЦИИ И ТИКЕР ВРЕМЕНИ
    private void showServerDetails(ServerResult server)
    {
        // Проявляем правую панель, когда выбрали сервер и устанавливаем название со статусом
        detailsScrollPane.setVisible(true);
        detailsScrollPane.setManaged(true);
        detailsTitle.setText("Сервер: " + server.name());
        updateAddressDisplay(server);
        detailsStatus.setText("Текущий статус: " + UiUtilities.getStatusText(server.status()));
        updateDetailsSwitchState(server);
        refreshServerDetailsTags(server);
        updateMetricComboForServer(server);

        // Выводим заметки, если есть
        if (server.notes() != null && !server.notes().trim().isEmpty())
        {
            notesBox.setVisible(true);
            notesBox.setManaged(true);
            detailsNotes.setText(server.notes());
        }
        else
        {
            notesBox.setVisible(false);
            notesBox.setManaged(false);
        }
    }

    private void updateMetricComboForServer(ServerResult server)
    {
        if (mapController == null || mapController.getDatabase() == null || server == null) return;

        boolean hasHardwareTag = false;
        try
        {
            hasHardwareTag = mapController.getDatabase().hasTag(server.id(), SystemTag.HARDWARE_ANALYTICS);
        }
        catch (Exception ignored) {}

        List<PingMetric> available = PingMetric.forServer(server.address(), hasHardwareTag);
        PingMetric previousMetric = metricComboBox.getValue();
        String previousScale = yScaleComboBox.getValue();

        metricComboBox.getItems().setAll(available);
        if (previousMetric != null && available.contains(previousMetric))
        {
            metricComboBox.setValue(previousMetric);
        }
        else
        {
            metricComboBox.getSelectionModel().selectFirst();
        }

        PingMetric currentMetric = metricComboBox.getValue();
        updateYScaleOptionsForMetric(currentMetric);

        // Если метрика осталась прежней (или новый список масштабов содержит старый предел) — восстанавливаем его
        if (previousScale != null && !yScaleComboBox.isDisabled() && yScaleComboBox.getItems().contains(previousScale))
        {
            yScaleComboBox.setValue(previousScale);
            applyYScaleSelection();
        }
    }

    private void refreshServerDetailsTags(ServerResult server)
    {
        if (mapController == null || mapController.getDatabase() == null) return;

        detailsTagsFlowPane.getChildren().clear();
        addTagToServerBtn.getItems().clear();

        try
        {
            var db = mapController.getDatabase();
            List<Tag> assignedTags = db.getTagsForServer(server.id());
            List<Tag> allTags = db.getTags();

            Set<Integer> assignedIds = new HashSet<>();
            for (Tag t : assignedTags)
            {
                assignedIds.add(t.id());

                // Создаём чип привязанного тега (клик по нему отвязывает тег)
                Button chip = new Button(t.name() + "  ✕");
                chip.getStyleClass().add("details-tag-chip");
                chip.setOnAction(e -> toggleServerTag(server, t, false));
                detailsTagsFlowPane.getChildren().add(chip);
            }

            if (assignedTags.isEmpty())
            {
                Label noTagsLabel = new Label("нет тегов");
                noTagsLabel.getStyleClass().add("label-regular");
                noTagsLabel.setOpacity(0.6);
                detailsTagsFlowPane.getChildren().add(noTagsLabel);
            }

            boolean serverHasCoords = AddServiceController.hasValidCoordinates(server.latitude(), server.longitude());

            // В выпадающее меню "+ Тег" добавляем только те теги, которых ещё нет у сервера
            for (Tag tag : allTags)
            {
                if (!assignedIds.contains(tag.id()))
                {
                    boolean isMapTag = SystemTag.SHOW_ON_MAP.key().equals(tag.key());

                    if (isMapTag && !serverHasCoords)
                    {
                        MenuItem disabledItem = new MenuItem(tag.name() + " (нет координат)");
                        disabledItem.setDisable(true);
                        addTagToServerBtn.getItems().add(disabledItem);
                    }
                    else
                    {
                        MenuItem item = new MenuItem(tag.name());
                        item.setOnAction(e -> toggleServerTag(server, tag, true));
                        addTagToServerBtn.getItems().add(item);
                    }
                }
            }

            addTagToServerBtn.setDisable(addTagToServerBtn.getItems().isEmpty());
        }
        catch (Exception e)
        {
            System.err.println("Ошибка загрузки тегов сервера: " + e.getMessage());
        }
    }

    private void toggleServerTag(ServerResult server, Tag tag, boolean attach)
    {
        try
        {
            var db = mapController.getDatabase();
            if (attach)
            {
                db.addTagToServer(server.id(), tag.id());
            }
            else
            {
                db.removeTagFromServer(server.id(), tag.id());
            }

            // Берем актуальную версию сервера из кэша
            ServerResult actualServer = currentServers.getOrDefault(server.id(), server);

            // Если сняли тег HARDWARE_ANALYTICS, а сервер в этот момент был на контроле — сбрасываем в ERROR
            if (!attach
                    && SystemTag.HARDWARE_ANALYTICS.key().equals(tag.key())
                    && actualServer.status() == ServerStatus.CONTROL)
            {
                db.updateServerStatus(actualServer.id(), ServerStatus.ERROR);
                mapController.applyStatusToUi(actualServer.id(), ServerStatus.ERROR);

                // Обновляем локальную ссылку и текст статуса на правой панели
                actualServer = currentServers.getOrDefault(actualServer.id(), actualServer);
                detailsStatus.setText("Текущий статус: " + UiUtilities.getStatusText(ServerStatus.ERROR));
            }

            // Обновляем чипы, свитч контроля на правой панели и кэш фильтров слева
            refreshServerDetailsTags(actualServer);
            updateMetricComboForServer(actualServer);
            updateDetailsSwitchState(actualServer);
            reloadTagFilterMenu();

            // Если переключили системный тег SHOW_ON_MAP — синхронизируем карту и боковую панель
            if (SystemTag.SHOW_ON_MAP.key().equals(tag.key()))
            {
                mapController.updateServerMapVisibility(actualServer, attach);
            }
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка", "Не удалось обновить тег: " + e.getMessage());
        }
    }

    private void updateDetailsSwitchState(ServerResult server)
    {
        if (mapController == null || mapController.getDatabase() == null || server == null) return;

        boolean hasHardwareTag = false;
        try
        {
            hasHardwareTag = mapController.getDatabase().hasTag(server.id(), SystemTag.HARDWARE_ANALYTICS);
        }
        catch (Exception e)
        {
            System.err.println("Ошибка проверки тега: " + e.getMessage());
        }

        boolean showSwitch = hasHardwareTag && (server.status() == ServerStatus.ERROR || server.status() == ServerStatus.CONTROL);
        detailsSwitchBox.setVisible(showSwitch);
        detailsSwitchBox.setManaged(showSwitch);

        if (showSwitch)
        {
            detailsStatusSwitch.setSelected(server.status() == ServerStatus.CONTROL);
            UiUtilities.applySwitchStyle(detailsStatusSwitch, server.status());
        }
    }

    public void onServerEdited(ServerResult updated)
    {
        ServerRowView rowView = serverRowsById.get(updated.id());
        if (rowView != null)
        {
            rowView.nameLabel.setText(updated.name());
        }
        if (selectedServerId != null && selectedServerId == updated.id())
        {
            showServerDetails(updated);
        }
        reloadTagFilterMenu();
    }

    private void onDeleteSelectedServer()
    {
        if (selectedServerId == null || mapController == null || mapController.getDatabase() == null)
        {
            return;
        }

        int targetId = selectedServerId;
        ServerResult current = currentServers.get(targetId);
        String serverName = (current != null) ? current.name() : ("ID " + targetId);

        javafx.scene.control.Alert confirm = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Удаление сервиса");
        confirm.setHeaderText("Удалить сервис «" + serverName + "»?");
        confirm.setContentText("Сервис и вся его история проверок будут безвозвратно удалены.");

        var result = confirm.showAndWait();
        if (result.isPresent() && result.get() == javafx.scene.control.ButtonType.OK)
        {
            try
            {
                mapController.getDatabase().removeServer(targetId);
                mapController.onServerDeleted(targetId);
            }
            catch (Exception e)
            {
                Viewer.showErrorAlert("Ошибка удаления", "Не удалось удалить сервис:\n" + e.getMessage());
            }
        }
    }
    
    private void updateAddressDisplay(ServerResult server)
    {
        if (server == null) return;

        if (isAddressRevealed)
        {
            detailsAddress.setText("Адрес: " + server.address());
            if (!toggleAddressVisibilityBtn.getStyleClass().contains("eye-btn-active"))
            {
                toggleAddressVisibilityBtn.getStyleClass().add("eye-btn-active");
            }
        }
        else
        {
            detailsAddress.setText("Адрес: ••••••••");
            toggleAddressVisibilityBtn.getStyleClass().remove("eye-btn-active");
        }
    }

    @FXML private void onToggleAddressVisibilityClick()
    {
        if (selectedServerId == null) return;

        isAddressRevealed = !isAddressRevealed;
        ServerResult current = currentServers.get(selectedServerId);
        updateAddressDisplay(current);
    }

    @FXML private void onCopyAddressClick()
    {
        if (selectedServerId == null) return;

        ServerResult current = currentServers.get(selectedServerId);
        if (current == null || current.address() == null || current.address().isEmpty()) return;

        // Копируем адрес в системный буфер обмена
        ClipboardContent content = new ClipboardContent();
        content.putString(current.address());
        Clipboard.getSystemClipboard().setContent(content);

        // Показываем краткий визуальный отклик на кнопке
        copyAddressButton.setText("✓ Скопировано");
        if (!copyAddressButton.getStyleClass().contains("copy-btn-success"))
        {
            copyAddressButton.getStyleClass().add("copy-btn-success");
        }

        PauseTransition pause = new PauseTransition(Duration.seconds(1.5));
        pause.setOnFinished(e -> {
            copyAddressButton.setText("Копировать");
            copyAddressButton.getStyleClass().remove("copy-btn-success");
        });
        pause.play();
    }

    @FXML private void onDetailsSwitchToggled()
    {
        if (selectedServerId == null || mapController == null || mapController.getDatabase() == null) return;

        ServerResult current = currentServers.get(selectedServerId);
        if (current == null) return;

        ServerStatus target = detailsStatusSwitch.isSelected() ? ServerStatus.CONTROL : ServerStatus.ERROR;

        try
        {
            mapController.getDatabase().updateServerStatus(current.id(), target);
            UiUtilities.applySwitchStyle(detailsStatusSwitch, target);
            detailsStatus.setText("Текущий статус: " + UiUtilities.getStatusText(target));

            // Обновляем статус в MapController (это автоматически обновит карту, masterServers и список слева)
            mapController.applyStatusToUi(current.id(), target);
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка изменения статуса", e.getMessage());
            detailsStatusSwitch.setSelected(current.status() == ServerStatus.CONTROL);
            UiUtilities.applySwitchStyle(detailsStatusSwitch, current.status());
        }
    }

    private void startLiveAxisTicker()
    {
        // Если тикер запущен - останавливаем
        stopLiveAxisTicker();

        // Запускаем тикер раз в секунду, если выбран сервер
        liveAxisTicker = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            if (!rootPane.isVisible() || !detailsScrollPane.isVisible() || selectedServerId == null)
            {
                return;
            }

            if (isLiveFollow)
            {
                // Если мы в live-режиме устанавливаем границы по оси x
                long now = System.currentTimeMillis();
                // Слева - текущее время минус выбранный промежуток
                xAxis.setLowerBound(now - currentWindowMillis);
                // Справа - текущее время, которое обновляется каждый тик
                xAxis.setUpperBound(now);
                // 6 интервалов для наглядности
                xAxis.setTickUnit(currentWindowMillis / 6.0);
            }

            // Каждые 5 секунд подтягиваем свежие точки из файла истории
            tickerSecondsCounter++;
            if (tickerSecondsCounter >= AppSettings.getPollingIntervalSec())
            {
                tickerSecondsCounter = 0;
                loadChartDataAsync();
            }
        }));

        // Запускаем на неограниченное время, пока где-то не выключим
        liveAxisTicker.setCycleCount(Timeline.INDEFINITE);
        liveAxisTicker.play();
    }

    public void stopLiveAxisTicker()
    {
        // Останавливаем тикер
        if (liveAxisTicker != null)
        {
            liveAxisTicker.stop();
        }
    }

    // 6. ГРАФИК: ИНИЦИАЛИЗАЦИЯ
    private void initChartControls()
    {
        // Заполняем список метрик
        metricComboBox.getItems().setAll(PingMetric.values());
        metricComboBox.getSelectionModel().selectFirst();
        metricComboBox.setOnAction(e -> {
            // При смене метрики обновляем визуал и перезагружаем данные
            PingMetric selectedMetric = metricComboBox.getValue();
            if (selectedMetric != null)
            {
                updateYScaleOptionsForMetric(selectedMetric);
                loadChartDataAsync();
            }
        });

        // Кнопки выбора промежутка времени
        ToggleGroup rangeGroup = new ToggleGroup();
        rangeBtn1.setToggleGroup(rangeGroup);
        rangeBtn2.setToggleGroup(rangeGroup);
        rangeBtn3.setToggleGroup(rangeGroup);
        rangeBtn4.setToggleGroup(rangeGroup);
        // При выборе изменяем масштаб по оси x
        applyConfiguredChartRanges();

        // Запрещаем снимать выделение со всех кнопок сразу (один период всегда активен)
        rangeGroup.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null && oldToggle != null)
            {
                oldToggle.setSelected(true);
            }
        });

        // Задаем размер для графика
        activityChart.setMinHeight(LayoutScale.scaled(260.0));
        activityChart.setPrefHeight(LayoutScale.scaled(300.0));

        // Координируем и устанавливаем размеры и параметры для осей и взаимодействия
        setupAxeX();
        setupYScaleControl();
        setupChartPanning();
        setupChartTooltip();
        setupWarningThresholdOverlay();

        // Запускаем тикер
        startLiveAxisTicker();
    }

    private void setupAxeX()
    {
        xAxis.setAutoRanging(false);
        // Не даем оси прилипнуть к нулю, чтобы нормально отображать диапазон
        xAxis.setForceZeroInRange(false);

        // Стили вывода даты и времени на ось
        DateTimeFormatter shortFmt = DateTimeFormatter.ofPattern("HH:mm:ss");
        DateTimeFormatter longFmt = DateTimeFormatter.ofPattern("dd.MM HH:mm");

        // Форматтер для времени (миллисекунды в норм время)
        xAxis.setTickLabelFormatter(new StringConverter<Number>()
        {
            @Override
            public String toString(Number millis)
            {
                // Преобразовываем миллисекунлы в норм формат
                LocalDateTime time = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(millis.longValue()),
                    ZoneId.systemDefault()
                );
                // Выбираем паттерн в заисимости от промежутка
                DateTimeFormatter fmt = (currentWindowMillis >= TimeUnit.HOURS.toMillis(24))
                        ? longFmt
                        : shortFmt;
                return time.format(fmt);  
            }

            @Override
            public Number fromString(String string)
            {
                return 0;
            }
        });

        // Устанавливаем начальное окно от (сейчас - 15 мин) до (сейчас)
        snapToLive();
    }

    private void setupYScaleControl()
    {
        updateYScaleOptionsForMetric(metricComboBox.getValue());
        // Выбираем потолок оси y
        yScaleComboBox.setOnAction(e -> applyYScaleSelection());
    }

    private void applyYScaleSelection()
    {
        // Применяем выбранную метрику
        // (В зависимости от метрики будут разные единицы измерения)
        String selected = yScaleComboBox.getValue();
        if (selected == null || yScaleComboBox.isDisabled())
        {
            return;
        }

        // Авто потолок
        if (selected.equals("Ось Y: Авто"))
        {
            yAxis.setAutoRanging(true);
        }
        else
        {
            double maxVal = Double.parseDouble(selected.replaceAll("[^0-9.]", ""));
            yAxis.setAutoRanging(false);
            yAxis.setLowerBound(0.0);
            yAxis.setUpperBound(maxVal);
            yAxis.setTickUnit(maxVal / 5.0);
        }
        updateWarningThresholdLine();
    }

    private void setupChartPanning()
    {
        // Обработчик для кнопки Live
        liveModeBtn.setOnAction(e -> {
            // Телепортируемся в данный момент времени
            snapToLive();
            // Подгружаем данные
            loadChartDataAsync();
        });

        // Обработчик нажатия мыши при дальнейшем перетаскивании с зажатой
        activityChart.setOnMousePressed(e -> {
            hideHoverOverlay();
            // Получаем текущую координату x
            lastMouseX = e.getX();
        });

        // Обработчик перетаскивания
        activityChart.setOnMouseDragged(e -> {
            hideHoverOverlay();
            // Считаем сдвиг мыши
            double deltaX = e.getX() - lastMouseX;
            lastMouseX = e.getX();

            // Ширина графика на экране
            double axisWidth = xAxis.getWidth();
            if (axisWidth <= 0) return;

            // Считаем видимый промежуток графика
            double visibleMillis = xAxis.getUpperBound() - xAxis.getLowerBound();

            // Считаем сколько миллисекунл в 1 пикселе при текущем промежутке
            double millisPerPixel = visibleMillis / axisWidth;

            // Умножаем на сдвиг в пикселях, чтобы понять на сколько по времени мы сдвинулись
            double shiftMillis = deltaX * millisPerPixel;

            // Устанавливаем новые границы с учетом сдвига
            long now = System.currentTimeMillis();
            double newUpper = xAxis.getUpperBound() - shiftMillis;
            double newLower = xAxis.getLowerBound() - shiftMillis;

            // Не пускаем правую границу в будущее
            if (newUpper >= now)
            {
                newUpper = now;
                newLower = now - visibleMillis;
                setLiveFollow(true);
            }
            else
            {
                setLiveFollow(false);
            }

            xAxis.setLowerBound(newLower);
            xAxis.setUpperBound(newUpper);
            xAxis.setTickUnit(visibleMillis / 6.0);
        });

        // Как только отпустили мышь после прокрутки — подгружаем детальные точки для нового диапазона
        activityChart.setOnMouseReleased(e -> {
            loadChartDataAsync();
        });
    }

    private void setupChartTooltip()
    {
        // Вертикальная линия-указатель
        crosshairLine = new Line();
        crosshairLine.getStyleClass().add("chart-crosshair-line");
        crosshairLine.setManaged(false);
        crosshairLine.setMouseTransparent(true);
        crosshairLine.setVisible(false);

        // Одна общая точка-маркер, которая бегает по кривой
        hoverDot = new Circle(LayoutScale.scaled(5.0));
        hoverDot.getStyleClass().add("chart-hover-dot");
        hoverDot.setManaged(false);
        hoverDot.setMouseTransparent(true);
        hoverDot.setVisible(false);

        // Внутренняя плашка с текстом
        hoverLabel = new Label();
        hoverLabel.getStyleClass().add("chart-tooltip");
        hoverLabel.setManaged(false);
        hoverLabel.setMouseTransparent(true);
        hoverLabel.setVisible(false);

        chartWrapper.getChildren().addAll(crosshairLine, hoverDot, hoverLabel);

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss");
        double offset = LayoutScale.scaled(12.0);

        activityChart.setOnMouseMoved(e -> {
            // Переводим X курсора в миллисекунды на оси X
            double xInAxis = xAxis.sceneToLocal(e.getSceneX(), e.getSceneY()).getX();
            Number xValue = xAxis.getValueForDisplay(xInAxis);

            if (xValue == null)
            {
                hideHoverOverlay();
                return;
            }

            long cursorMillis = xValue.longValue();
            long visibleMin = (long) xAxis.getLowerBound();
            long visibleMax = (long) xAxis.getUpperBound();

            // Ищем ближайшую точку среди всех серий
            XYChart.Data<Number, Number> nearest = null;
            long minDiff = Long.MAX_VALUE;

            for (var series : activityChart.getData())
            {
                for (var point : series.getData())
                {
                    long pointMillis = point.getXValue().longValue();

                    // Игнорируем точки из буфера, которые находятся за пределами видимой области графика
                    if (pointMillis < visibleMin || pointMillis > visibleMax)
                    {
                        continue;
                    }

                    long diff = Math.abs(pointMillis - cursorMillis);
                    if (diff < minDiff)
                    {
                        minDiff = diff;
                        nearest = point;
                    }
                }
            }

            if (nearest != null && minDiff <= currentWindowMillis * 0.03)
            {
                // Вычисляем точные экранные координаты найденной точки на осях
                double displayX = xAxis.getDisplayPosition(nearest.getXValue());
                double displayY = yAxis.getDisplayPosition(nearest.getYValue());

                var pointInWrapper = chartWrapper.sceneToLocal(
                        xAxis.localToScene(displayX, 0).getX(),
                        yAxis.localToScene(0, displayY).getY()
                );

                // Границы области построения по вертикали для линии-визира
                double plotTopY = chartWrapper.sceneToLocal(yAxis.localToScene(0, 0)).getY();
                double plotBottomY = chartWrapper.sceneToLocal(yAxis.localToScene(0, yAxis.getHeight())).getY();

                // Ставим вертикальную линию и точку строго на найденный узел графика
                crosshairLine.setStartX(pointInWrapper.getX());
                crosshairLine.setEndX(pointInWrapper.getX());
                crosshairLine.setStartY(plotTopY);
                crosshairLine.setEndY(plotBottomY);
                crosshairLine.setVisible(true);

                hoverDot.setCenterX(pointInWrapper.getX());
                hoverDot.setCenterY(pointInWrapper.getY());
                hoverDot.setVisible(true);

                // Форматируем текст плашки
                PingMetric metric = metricComboBox.getValue();
                LocalDateTime time = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(nearest.getXValue().longValue()),
                        ZoneId.systemDefault()
                );

                String valStr = (metric == PingMetric.HTTP_CODE)
                        ? String.format("%.0f", nearest.getYValue().doubleValue())
                        : String.format(java.util.Locale.US, "%.3f %s",
                                nearest.getYValue().doubleValue(),
                                metric != null ? metric.getUnit() : "").trim();

                hoverLabel.setText(time.format(fmt) + "  •  " + valStr);
                hoverLabel.autosize();

                // Позиционируем плашку рядом с курсором, не давая ей уйти за правый край графика
                var cursorInWrapper = chartWrapper.sceneToLocal(e.getSceneX(), e.getSceneY());
                double labelX = cursorInWrapper.getX() + offset;
                if (labelX + hoverLabel.getWidth() > chartWrapper.getWidth())
                {
                    labelX = cursorInWrapper.getX() - hoverLabel.getWidth() - offset;
                }
                double labelY = Math.max(plotTopY, cursorInWrapper.getY() - hoverLabel.getHeight() - offset);

                hoverLabel.relocate(labelX, labelY);
                hoverLabel.setVisible(true);
            }
            else
            {
                hideHoverOverlay();
            }
        });

        activityChart.setOnMouseExited(e -> hideHoverOverlay());
    }

    private void setupWarningThresholdOverlay()
    {
        warningThresholdLine = new Line();
        warningThresholdLine.getStyleClass().add("chart-threshold-line");
        warningThresholdLine.setManaged(false);
        warningThresholdLine.setMouseTransparent(true);
        warningThresholdLine.setVisible(false);

        warningThresholdLabel = new Label();
        warningThresholdLabel.getStyleClass().add("chart-threshold-label");
        warningThresholdLabel.setManaged(false);
        warningThresholdLabel.setMouseTransparent(true);
        warningThresholdLabel.setVisible(false);

        chartWrapper.getChildren().addAll(warningThresholdLine, warningThresholdLabel);

        // Автоматически пересчитываем позицию при изменении высоты/ширины осей или границ шкалы Y
        yAxis.lowerBoundProperty().addListener((obs, o, n) -> updateWarningThresholdLine());
        yAxis.upperBoundProperty().addListener((obs, o, n) -> updateWarningThresholdLine());
        yAxis.heightProperty().addListener((obs, o, n) -> updateWarningThresholdLine());
        xAxis.widthProperty().addListener((obs, o, n) -> updateWarningThresholdLine());
        yAxis.needsLayoutProperty().addListener((obs, o, n) -> {
            if (!n) updateWarningThresholdLine(); // Срабатывает ровно в момент завершения расчёта оси
        });
    }

    private void hideHoverOverlay()
    {
        if (crosshairLine != null) crosshairLine.setVisible(false);
        if (hoverDot != null) hoverDot.setVisible(false);
        if (hoverLabel != null) hoverLabel.setVisible(false);
    }

    public void updateWarningThresholdLine()
    {
        if (warningThresholdLine == null || warningThresholdLabel == null) return;

        PingMetric metric = metricComboBox.getValue();
        // Порог имеет смысл только для временных метрик (в секундах)
        boolean isTimeMetric = metric != null
                && !metric.isHardware()
                && metric != PingMetric.DOWNLOAD_SPEED
                && metric != PingMetric.HTTP_CODE;

        if (!isTimeMetric || !detailsScrollPane.isVisible() || yAxis.getHeight() <= 0 || xAxis.getWidth() <= 0)
        {
            warningThresholdLine.setVisible(false);
            warningThresholdLabel.setVisible(false);
            return;
        }

        double threshold = AppSettings.getWarningThresholdSec();

        // Если линия порога находится выше потолка или ниже дна оси Y — прячем её, чтобы не вылезала за график
        if (threshold < yAxis.getLowerBound() || threshold > yAxis.getUpperBound())
        {
            warningThresholdLine.setVisible(false);
            warningThresholdLabel.setVisible(false);
            return;
        }

        double displayY = yAxis.getDisplayPosition(threshold);
        double yInWrapper = chartWrapper.sceneToLocal(yAxis.localToScene(0, displayY)).getY();
        double leftX = chartWrapper.sceneToLocal(xAxis.localToScene(0, 0)).getX();
        double rightX = chartWrapper.sceneToLocal(xAxis.localToScene(xAxis.getWidth(), 0)).getX();

        warningThresholdLine.setStartX(leftX);
        warningThresholdLine.setEndX(rightX);
        warningThresholdLine.setStartY(yInWrapper);
        warningThresholdLine.setEndY(yInWrapper);
        warningThresholdLine.setVisible(true);

        warningThresholdLabel.setText(String.format(java.util.Locale.US, "WARNING: %.2f с", threshold));
        warningThresholdLabel.autosize();

        double pad = LayoutScale.scaled(6.0);
        double labelY = Math.max(0, yInWrapper - warningThresholdLabel.getHeight() - LayoutScale.scaled(3.0));
        warningThresholdLabel.relocate(leftX + pad, labelY);
        warningThresholdLabel.setVisible(true);
    }
    
    // 7. ГРАФИК: ЗАГРУЗКА И ОБНОВЛЕНИЕ ДАННЫХ
    private void loadChartDataAsync()
    {
        hideHoverOverlay();

        if (selectedServerId == null)
        {
            return;
        }

        // Фиксируем все основные данные, чтобы ничего не сломалось при загрузке
        final int targetServerId = selectedServerId;
        final PingMetric selectedMetric = metricComboBox.getValue();
        final long windowMillis = this.currentWindowMillis;
        final long visibleLower = (long) xAxis.getLowerBound();
        final long visibleUpper = (long) xAxis.getUpperBound();

        if (selectedMetric == null) return;

        // Задача подгрузки данных
        Task<ChartLoadResult> task = new Task<>()
        {
            @Override
            protected ChartLoadResult call() throws Exception
            {
                // Данные будем получать для +- 1 окна по сторонам, чтобы не было тормозов при перетаскивании
                long fetchStartMillis = visibleLower - windowMillis;
                long fetchEndMillis = visibleUpper + windowMillis;

                // Переводим пиксели в конкретное время
                LocalDateTime from = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(fetchStartMillis), ZoneId.systemDefault());
                LocalDateTime to = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(fetchEndMillis), ZoneId.systemDefault());


                // ВЕТКА 1: АППАРАТНЫЕ МЕТРИКИ (HardwareHistory)
                if (selectedMetric.isHardware())
                {
                    List<HardwareHistory.HistoryEntry> allHw = HardwareHistory.GetBetween(targetServerId, from, to);
                    if (allHw.isEmpty())
                    {
                        return new ChartLoadResult(List.of(), null, null, null, null);
                    }

                    double sum = 0.0;
                    double min = Double.MAX_VALUE;
                    double max = -Double.MAX_VALUE;
                    int okCount = 0;
                    List<HardwareHistory.HistoryEntry> visibleHw = new java.util.ArrayList<>();

                    for (HardwareHistory.HistoryEntry entry : allHw)
                    {
                        long tsMillis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                        if (tsMillis < visibleLower || tsMillis > visibleUpper) continue;

                        visibleHw.add(entry);
                        if (entry.hardware().success())
                        {
                            double val = selectedMetric.extractHardware(entry.hardware());
                            sum += val;
                            if (val < min) min = val;
                            if (val > max) max = val;
                            okCount++;
                        }
                    }

                    Double avg = okCount > 0 ? sum / okCount : null;
                    Double minVal = okCount > 0 ? min : null;
                    Double maxVal = okCount > 0 ? max : null;
                    Double uptime = HardwareHistory.Availability(visibleHw);

                    List<XYChart.Series<Number, Number>> seriesList = buildHardwareSeriesWithGaps(allHw, selectedMetric);
                    return new ChartLoadResult(seriesList, avg, minVal, maxVal, uptime);
                }

                // ВЕТКА 2: СЕТЕВЫЕ МЕТРИКИ (PingHistory)
                // Поучаем список характеристик за необходимый промежуток
                List<PingHistory.HistoryEntry> allFetched = PingHistory.GetBetween(targetServerId, from, to);

                // Если ничего не пришло, значит сервер не пинговался. Возвращаем пустой результат
                if (allFetched.isEmpty())
                {
                    return new ChartLoadResult(List.of(), null, null, null, null);
                }

                // Сводная статистика по точкам в видимом окне
                double sum = 0.0;
                double min = Double.MAX_VALUE;
                double max = -Double.MAX_VALUE;
                List<PingHistory.HistoryEntry> visibleEntries = new java.util.ArrayList<>();

                for (PingHistory.HistoryEntry entry : allFetched)
                {
                    long tsMillis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    if (tsMillis < visibleLower || tsMillis > visibleUpper)
                    {
                        continue;
                    }

                    visibleEntries.add(entry);

                    double val = selectedMetric.extract(entry.ping());
                    sum += val;
                    if (val < min) min = val;
                    if (val > max) max = val;
                }

                int visibleCount = visibleEntries.size();
                Double avg = visibleCount > 0 ? sum / visibleCount : null;
                Double minVal = visibleCount > 0 ? min : null;
                Double maxVal = visibleCount > 0 ? max : null;
                Double uptime = PingHistory.Uptime(visibleEntries);

                // Собираем список серий для построения
                List<XYChart.Series<Number, Number>> seriesList = buildSeriesWithGaps(allFetched, selectedMetric);

                // Возвращаем результат со статистикой и сериями
                return new ChartLoadResult(seriesList, avg, minVal, maxVal, uptime);
            }
        };

        task.setOnSucceeded(e -> {
            // Если проблемы с выбором сервера при загрузке или выполнении задания - выходим
            if (selectedServerId == null || selectedServerId != targetServerId)
            {
                return;
            }

            ChartLoadResult res = task.getValue();

            // Рисуем на графике серии
            activityChart.getData().setAll(res.seriesList());

            // Обновляем статистику
            updateStatCards(res, selectedMetric);
            updateWarningThresholdLine();
        });

        task.setOnFailed(e -> {
            task.getException().printStackTrace();
        });

        new Thread(task).start();
    }

    private void updateYScaleOptionsForMetric(PingMetric metric)
    {
        // Метод меняет набор вариантов потолка по оси y в зависимости от единицы измерения метрики
        if (metric == null) return;

        // По умолчанию даем возможность выбора и устанавливаем авто потолок
        yScaleComboBox.setDisable(false);
        yAxis.setAutoRanging(true);

        switch (metric)
        {
            case HTTP_CODE -> {
                yScaleComboBox.getItems().setAll("Фикс: 0–600");
                yScaleComboBox.getSelectionModel().selectFirst();
                // для http кода не даем выбора, потому что числа фиксированные
                yScaleComboBox.setDisable(true);

                yAxis.setAutoRanging(false);
                yAxis.setLowerBound(0.0);
                yAxis.setUpperBound(600.0);
                yAxis.setTickUnit(100.0);
            }
            case HW_CPU_USAGE, HW_RAM_USAGE -> {
                yScaleComboBox.getItems().setAll("Фикс: 0–100%");
                yScaleComboBox.getSelectionModel().selectFirst();
                yScaleComboBox.setDisable(true);

                yAxis.setAutoRanging(false);
                yAxis.setLowerBound(0.0);
                yAxis.setUpperBound(100.0);
                yAxis.setTickUnit(20.0);
            }
            case DOWNLOAD_SPEED, HW_RX_SPEED, HW_TX_SPEED -> {
                yScaleComboBox.getItems().setAll(
                        "Ось Y: Авто",
                        "Макс: 100 КБ/с",
                        "Макс: 1024 КБ/с",
                        "Макс: 10240 КБ/с"
                );
                yScaleComboBox.getSelectionModel().selectFirst();
            }
            case TOTAL_TIME, TTFB, DNS_TIME, TCP_TIME, TLS_TIME -> {
                yScaleComboBox.getItems().setAll(
                        "Ось Y: Авто",
                        "Макс: 0.5 с",
                        "Макс: 1.0 с",
                        "Макс: 3.0 с",
                        "Макс: 10.0 с"
                );
                yScaleComboBox.getSelectionModel().selectFirst();
            }
        }
    }

    private List<XYChart.Series<Number, Number>> buildSeriesWithGaps(List<PingHistory.HistoryEntry> entries, PingMetric metric)
    {
        // Метод для прореживания и создания разрывов. Для каждого участка - своя серия
        List<XYChart.Series<Number, Number>> resultSeries = new java.util.ArrayList<>();
        if (entries.isEmpty()) return resultSeries;

        long maxGapMillis = TimeUnit.SECONDS.toMillis(60); // Разрыв, если не отвечает дольше минуты

        // Делим сырой список на непрерывные сегменты по разрывам
        List<List<PingHistory.HistoryEntry>> segments = new java.util.ArrayList<>();
        List<PingHistory.HistoryEntry> currentSegment = new java.util.ArrayList<>();
        // Стартовая точка
        long prevMillis = -1;

        for (PingHistory.HistoryEntry entry : entries)
        {
            // Получаем время для каждого пинга
            long millis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (prevMillis != -1 && (millis - prevMillis) > maxGapMillis)
            {
                // Если мы не на первом пинге и при этом есть разрыв, то добавляем новый сегмент
                segments.add(currentSegment);
                // Сдвигаем текущий сегмент
                currentSegment = new java.util.ArrayList<>();
            }
            // Если у нас первый пинг или нет разрыва, то добавляем пинг в текущий сегмент
            currentSegment.add(entry);
            // Сдвигаем точку просмотра во времени
            prevMillis = millis;
        }
        if (!currentSegment.isEmpty())
        {
            // Добавляем последний сегмент после полного просмотра
            segments.add(currentSegment);
        }

        // Каждый сегмент прореживаем пропорционально его доле и превращаем в отдельную серию
        int totalEntries = entries.size();
        for (List<PingHistory.HistoryEntry> segment : segments)
        {
            // Считаем количество точек пропорционально размеру сегмента
            int allowedPoints = Math.max(2, (int) Math.round(((double) segment.size() / totalEntries) * MAX_CHART_POINTS));
            XYChart.Series<Number, Number> series = new XYChart.Series<>();

            if (segment.size() <= allowedPoints)
            {
                // Если все точки уместись в сегмент - прореживать не надо
                for (PingHistory.HistoryEntry entry : segment)
                {
                    long millis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    // Добавляем в серию новую точку
                    series.getData().add(new XYChart.Data<>(millis, metric.extract(entry.ping())));
                }
            }
            else
            {
                // Используем "бакетинг" - разбиваем множество точек на группы,
                // которых столько, сколько мы планируем нарисовать точек на графике.
                // И для каждой группы ищем среднее и делаем его точкой
                double bucketSize = (double) segment.size() / allowedPoints;
                for (int i = 0; i < allowedPoints; i++)
                {
                    // Считаем начало и конец группы
                    int start = (int) (i * bucketSize);
                    int end = Math.min(segment.size(), (int) ((i + 1) * bucketSize));
                    if (start >= end) continue;

                    double sumVal = 0.0;
                    long sumTime = 0L;
                    // Количество точек в каждой группе
                    int count = end - start;

                    for (int j = start; j < end; j++)
                    {
                        // Считаем сумму по времени и метрике для всех точек группы
                        PingHistory.HistoryEntry entry = segment.get(j);
                        sumVal += metric.extract(entry.ping());
                        sumTime += entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    }
                    // Добавляем в серию точку со средним значением
                    series.getData().add(new XYChart.Data<>(sumTime / count, sumVal / count));
                }
            }
            // Дабавляем к сериям прореженную серию
            resultSeries.add(series);
        }

        // Возвращаем прореженные по необходимости и разделенные разрывами серии
        return resultSeries;
    }

    private List<XYChart.Series<Number, Number>> buildHardwareSeriesWithGaps(
            List<HardwareHistory.HistoryEntry> entries, PingMetric metric)
    {
        List<XYChart.Series<Number, Number>> resultSeries = new java.util.ArrayList<>();
        if (entries.isEmpty()) return resultSeries;

        long maxGapMillis = TimeUnit.SECONDS.toMillis(60);
        List<List<HardwareHistory.HistoryEntry>> segments = new java.util.ArrayList<>();
        List<HardwareHistory.HistoryEntry> currentSegment = new java.util.ArrayList<>();
        long prevMillis = -1;

        for (HardwareHistory.HistoryEntry entry : entries)
        {
            long millis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

            if (!entry.hardware().success() || (prevMillis != -1 && (millis - prevMillis) > maxGapMillis))
            {
                if (!currentSegment.isEmpty())
                {
                    segments.add(currentSegment);
                    currentSegment = new java.util.ArrayList<>();
                }
                if (!entry.hardware().success())
                {
                    prevMillis = millis;
                    continue;
                }
            }

            currentSegment.add(entry);
            prevMillis = millis;
        }
        if (!currentSegment.isEmpty())
        {
            segments.add(currentSegment);
        }

        int totalEntries = Math.max(1, entries.size());
        for (List<HardwareHistory.HistoryEntry> segment : segments)
        {
            int allowedPoints = Math.max(2, (int) Math.round(((double) segment.size() / totalEntries) * MAX_CHART_POINTS));
            XYChart.Series<Number, Number> series = new XYChart.Series<>();

            if (segment.size() <= allowedPoints)
            {
                for (HardwareHistory.HistoryEntry entry : segment)
                {
                    long millis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    series.getData().add(new XYChart.Data<>(millis, metric.extractHardware(entry.hardware())));
                }
            }
            else
            {
                double bucketSize = (double) segment.size() / allowedPoints;
                for (int i = 0; i < allowedPoints; i++)
                {
                    int start = (int) (i * bucketSize);
                    int end = Math.min(segment.size(), (int) ((i + 1) * bucketSize));
                    if (start >= end) continue;

                    double sumVal = 0.0;
                    long sumTime = 0L;
                    int count = end - start;

                    for (int j = start; j < end; j++)
                    {
                        HardwareHistory.HistoryEntry entry = segment.get(j);
                        sumVal += metric.extractHardware(entry.hardware());
                        sumTime += entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    }
                    series.getData().add(new XYChart.Data<>(sumTime / count, sumVal / count));
                }
            }

            resultSeries.add(series);
        }

        return resultSeries;
    }

    private void updateStatCards(ChartLoadResult res, PingMetric metric)
    {
        // Если ничего не получили - пишем прочерки
        if (res.avg() == null)
        {
            avgStatLabel.setText("—");
            minStatLabel.setText("—");
            maxStatLabel.setText("—");
            uptimeStatLabel.setText("—");
            return;
        }

        // Получаем формат метрики и единицу измерения
        String fmt;
        if (metric == PingMetric.HTTP_CODE)
        {
            fmt = "%.0f";
        }
        else if (metric == PingMetric.HW_CPU_USAGE || metric == PingMetric.HW_RAM_USAGE)
        {
            fmt = "%.1f %s";
        }
        else
        {
            fmt = "%.3f %s";
        }
        String unit = metric.getUnit();

        // Пишем полученную статистику
        avgStatLabel.setText(String.format(java.util.Locale.US, fmt, res.avg(), unit).trim());
        minStatLabel.setText(String.format(java.util.Locale.US, fmt, res.min(), unit).trim());
        maxStatLabel.setText(String.format(java.util.Locale.US, fmt, res.max(), unit).trim());
        uptimeStatLabel.setText(String.format(java.util.Locale.US, "%.1f%%", res.uptime()));
    }

    // 8. ГРАФИК: LIVE-РЕЖИМ И ОКНО
    private void snapToLive()
    {
        // Ставим окно в данный момент времени и меняем текст кнопки
        setLiveFollow(true);
        long now = System.currentTimeMillis();
        xAxis.setLowerBound(now - currentWindowMillis);
        xAxis.setUpperBound(now);
        xAxis.setTickUnit(currentWindowMillis / 6.0);
    }

    private void setLiveFollow(boolean live)
    {
        // Меняем текст и стиль live-кнопки
        this.isLiveFollow = live;
        if (live)
        {
            liveModeBtn.setText("● Live");
            liveModeBtn.getStyleClass().remove("paused");
        }
        else
        {
            liveModeBtn.setText("Live ➔");
            if (!liveModeBtn.getStyleClass().contains("paused"))
            {
                liveModeBtn.getStyleClass().add("paused");
            }
        }
    }

    private void setChartWindow(long newWindowMillis)
    {
        this.currentWindowMillis = newWindowMillis;

        // Если в live-режиме, обновляем позицию для каждого тика
        if (isLiveFollow)
        {
            snapToLive();
        }
        else
        {
            // Если пользователь изучает прошлое — масштабируем вокруг центра текущего экрана
            double center = (xAxis.getLowerBound() + xAxis.getUpperBound()) / 2.0;
            long now = System.currentTimeMillis();

            double newUpper = center + (newWindowMillis / 2.0);
            double newLower = center - (newWindowMillis / 2.0);

            // Если пытаемся пролистать в будущее - упираемся в настоящий момент
            if (newUpper >= now)
            {
                newUpper = now;
                newLower = now - newWindowMillis;
                setLiveFollow(true);
            }

            // Перезагрузка данных для нового диапазона
            xAxis.setLowerBound(newLower);
            xAxis.setUpperBound(newUpper);
            xAxis.setTickUnit(newWindowMillis / 6.0);
        }

        loadChartDataAsync();
    }

    public void applyConfiguredChartRanges()
    {
        List<ChartRange> ranges = AppSettings.getChartRanges();
        ToggleButton[] buttons = { rangeBtn1, rangeBtn2, rangeBtn3, rangeBtn4 };

        for (int i = 0; i < 4; i++)
        {
            ChartRange range = ranges.get(i);
            ToggleButton btn = buttons[i];
            btn.setText(range.getLabel());
            btn.setOnAction(e -> setChartWindow(range.getMillis()));
        }

        // Активируем первый период по умолчанию, чтобы окно сразу соответствовало кнопке
        buttons[0].setSelected(true);
        setChartWindow(ranges.get(0).getMillis());
    }

    // 9. ОБНОВЛЕНИЕ ВИЗУАЛА
    private void updateStatusSummaryCounts()
    {
        if (mapController == null || totalCountLabel == null) return;

        int total = 0;
        int ok = 0;
        int warning = 0;
        int error = 0;
        int control = 0;

        for (ServerResult s : mapController.getMasterServers())
        {
            total++;
            switch (s.status())
            {
                case OK -> ok++;
                case WARNING -> warning++;
                case ERROR -> error++;
                case CONTROL -> control++;
            }
        }

        totalCountLabel.setText("Всего: " + total);
        okCountLabel.setText(String.valueOf(ok));
        warningCountLabel.setText(String.valueOf(warning));
        errorCountLabel.setText(String.valueOf(error));
        controlCountLabel.setText(String.valueOf(control));
    }

    private void updateSelectedRowHighlight()
    {
        for (var entry : serverRowsById.entrySet())
        {
            HBox row = entry.getValue().container;
            boolean isSelected = (selectedServerId != null && entry.getKey().equals(selectedServerId));

            if (isSelected)
            {
                if (!row.getStyleClass().contains("server-row-selected"))
                {
                    row.getStyleClass().add("server-row-selected");
                }
            }
            else
            {
                row.getStyleClass().remove("server-row-selected");
            }
        }
    }

    // 10. ОТЧЕТ
    @FXML
    private void onCreateReportClick()
    {
        if (selectedServerId == null || mapController == null) return;
        ServerResult current = currentServers.get(selectedServerId);
        if (current != null)
        {
            mapController.openReportBuilderDialog(current);
        }
    }
}