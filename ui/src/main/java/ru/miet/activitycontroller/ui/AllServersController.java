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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import ru.miet.activitycontroller.core.Database.ServerResult;
import ru.miet.activitycontroller.core.PingHistory;
import javafx.scene.control.CheckMenuItem;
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
    @FXML private Label detailsStatus;
    @FXML private VBox notesBox;
    @FXML private Label notesLabel;
    @FXML private TextArea detailsNotes;

    // График
    @FXML private VBox chartSection;
    @FXML private ComboBox<PingMetric> metricComboBox;
    @FXML private ComboBox<String> yScaleComboBox;
    @FXML private ToggleButton range15mBtn;
    @FXML private ToggleButton range1hBtn;
    @FXML private ToggleButton range24hBtn;
    @FXML private ToggleButton range7dBtn;
    @FXML private Label avgStatLabel;
    @FXML private Label minStatLabel;
    @FXML private Label maxStatLabel;
    @FXML private Label uptimeStatLabel;
    @FXML private LineChart<Number, Number> activityChart;
    @FXML private NumberAxis xAxis;
    @FXML private NumberAxis yAxis;
    @FXML private Button liveModeBtn;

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
    private boolean isResponseTimeSortActive = false;
    private final Map<Integer, Double> avgResponseCache = new ConcurrentHashMap<>();

    // График
    private boolean isLiveFollow = true;
    private long currentWindowMillis = TimeUnit.MINUTES.toMillis(15); // По умолчанию 15 мин
    private double lastMouseX;
    private Timeline liveAxisTicker;
    private int tickerSecondsCounter = 0;
    private static final int MAX_CHART_POINTS = 400;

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
        });

        // Привязка обработчиков нажатий
        backButton.setOnAction(e -> mapController.showMapView());
        addButton.setOnAction(e -> mapController.onAddServiceFromList());
        reverseSortButton.setOnAction(e -> toggleSortDirection());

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
        // TODO: реализовать сортировку по стабильности (% успешных пингов)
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
            ServerResult current = currentServers.getOrDefault(server.id(), server);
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
        detailsStatus.setText("Текущий статус: " + UiUtilities.getStatusText(server.status()));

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
            if (tickerSecondsCounter >= 5)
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
        range15mBtn.setToggleGroup(rangeGroup);
        range1hBtn.setToggleGroup(rangeGroup);
        range24hBtn.setToggleGroup(rangeGroup);
        range7dBtn.setToggleGroup(rangeGroup);
        // При выборе изменяем масштаб по оси x
        range15mBtn.setOnAction(e -> setChartWindow(TimeUnit.MINUTES.toMillis(15)));
        range1hBtn.setOnAction(e -> setChartWindow(TimeUnit.HOURS.toMillis(1)));
        range24hBtn.setOnAction(e -> setChartWindow(TimeUnit.HOURS.toMillis(24)));
        range7dBtn.setOnAction(e -> setChartWindow(TimeUnit.DAYS.toMillis(7)));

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
        // Применяем выбранную метрику
        // (В зависимости от метрики будут разные единицы измерения)
        updateYScaleOptionsForMetric(metricComboBox.getValue());

        yScaleComboBox.setOnAction(e -> {
            // Выбираем потолок оси y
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
                // Вытаскиваем число из строк вида "Макс: 3.0 с" или "Макс: 1024 КБ/с"
                double maxVal = Double.parseDouble(selected.replaceAll("[^0-9.]", ""));
                yAxis.setAutoRanging(false);
                yAxis.setLowerBound(0.0);
                yAxis.setUpperBound(maxVal);
                yAxis.setTickUnit(maxVal / 5.0);
            }
        });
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
            // Получаем текущую координату x
            lastMouseX = e.getX();
        });

        // Обработчик перетаскивания
        activityChart.setOnMouseDragged(e -> {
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

    // 7. ГРАФИК: ЗАГРУЗКА И ОБНОВЛЕНИЕ ДАННЫХ
    private void loadChartDataAsync()
    {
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
                int successCount = 0;
                int visibleCount = 0;

                for (PingHistory.HistoryEntry entry : allFetched)
                {
                    // Для каждого пинга из промежутка получаем время, когда он прошел
                    long tsMillis = entry.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    
                    // Если пинг прошел вне видимого промежутка - не обращаем внимания и пропускаем
                    if (tsMillis < visibleLower || tsMillis > visibleUpper)
                    {
                        continue;
                    }

                    // Получаем результат пинга
                    var ping = entry.ping();

                    // Если пинг удачный - запоминаем для статистики
                    if (ping.httpCode() >= 200 && ping.httpCode() < 400)
                    {
                        successCount++;
                    }

                    // Получаем значение в зависимости от выбранной метрики
                    double val = selectedMetric.extract(ping);
                    // Пересчитываем сумму, минимальное и максимальное
                    sum += val;
                    if (val < min) min = val;
                    if (val > max) max = val;
                    visibleCount++;
                }

                // Пройдя по всем пингам, фиксируем статистику
                Double avg = visibleCount > 0 ? sum / visibleCount : null;
                Double minVal = visibleCount > 0 ? min : null;
                Double maxVal = visibleCount > 0 ? max : null;
                Double uptime = visibleCount > 0 ? (successCount * 100.0) / visibleCount : null;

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
            case DOWNLOAD_SPEED -> {
                // Скорость в КБ/с
                yScaleComboBox.getItems().setAll(
                        "Ось Y: Авто",
                        "Макс: 100 КБ/с",
                        "Макс: 1024 КБ/с",
                        "Макс: 10240 КБ/с"
                );
                yScaleComboBox.getSelectionModel().selectFirst();
            }
            case TOTAL_TIME, TTFB, DNS_TIME, TCP_TIME, TLS_TIME -> {
                // Время в с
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
        String fmt = (metric == PingMetric.HTTP_CODE) ? "%.0f" : "%.3f %s";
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
}