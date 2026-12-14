package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.Database.ServerResult;
import ru.miet.activitycontroller.core.HardwareHistory;
import ru.miet.activitycontroller.core.PingHistory;
import ru.miet.activitycontroller.core.SystemTag;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import ru.miet.activitycontroller.core.AppSettings;
import ru.miet.activitycontroller.core.EmailClient;
import ru.miet.activitycontroller.core.PingHistory;
import ru.miet.activitycontroller.core.HardwareHistory;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import com.lowagie.text.Document;
import javafx.embed.swing.SwingFXUtils;

public class ReportBuilderController
{
    // FXML поля
    @FXML private Label serverNameBadge;
    @FXML private DatePicker fromDatePicker;
    @FXML private TextField fromTimeField;
    @FXML private DatePicker toDatePicker;
    @FXML private TextField toTimeField;

    @FXML private ToggleButton preset10mBtn;
    @FXML private ToggleButton preset1hBtn;
    @FXML private ToggleButton preset24hBtn;
    @FXML private ToggleButton preset7dBtn;

    @FXML private CheckBox includeSummaryCheck;
    @FXML private CheckBox includeIncidentsCheck;
    @FXML private CheckBox includeRecentLogsCheck;
    @FXML private TextField recentLogsLimitField;

    @FXML private Label chartsCountLabel;
    @FXML private Button addChartSlotBtn;
    @FXML private VBox chartsSlotsContainer;

    @FXML private TextField recipientEmailField;
    @FXML private Button sendEmailBtn;
    @FXML private Button savePdfBtn;

    // Константы
    private static final int MAX_CHARTS = 8;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private final List<ChartSlotRow> chartSlots = new ArrayList<>();

    // Остальные поля
    private ServerResult server;
    private Database database;
    private boolean hasHardwareTag = false;
    private ToggleGroup presetToggleGroup;
    private boolean isApplyingPreset = false;

    // Внутренняя модель одного настроенного графика в конструкторе
    private static class ChartSlotRow
    {
        final VBox rootBox;
        final Label indexLabel;
        final ComboBox<PingMetric> metricCombo;
        final ComboBox<String> yScaleCombo;
        final TextField noteField;

        ChartSlotRow(VBox rootBox, Label indexLabel, ComboBox<PingMetric> metricCombo,
                     ComboBox<String> yScaleCombo, TextField noteField)
        {
            this.rootBox = rootBox;
            this.indexLabel = indexLabel;
            this.metricCombo = metricCombo;
            this.yScaleCombo = yScaleCombo;
            this.noteField = noteField;
        }
    }

    // Публичная конфигурация, которая передаётся в генератор отчётов
    public record ChartSpec(PingMetric metric, Double yMaxLimit, String comment) {}

    public record ReportConfig(
            ServerResult server,
            LocalDateTime from,
            LocalDateTime to,
            boolean includeSummary,
            boolean includeIncidents,
            int recentLogsLimit,
            List<ChartSpec> charts
    ) {}

    // ЗАВИСИМОСТИ И ИНИЦИАЛИЗАЦИЯ
    public void setDependencies(ServerResult server, Database database)
    {
        this.server = server;
        this.database = database;

        if (server != null)
        {
            serverNameBadge.setText(server.name());
            try
            {
                if (database != null)
                {
                    hasHardwareTag = database.hasTag(server.id(), SystemTag.HARDWARE_ANALYTICS);
                }
            }
            catch (Exception ignored) {}
        }

        // По умолчанию ставим период "Последние 24 часа" и 1 базовый график
        applyPresetMinutes(60 * 24, preset24hBtn);
        onAddChartSlotClick();
    }

    @FXML
    public void initialize()
    {
        double timeWidth = LayoutScale.scaled(90.0);
        fromTimeField.setMinWidth(timeWidth);
        fromTimeField.setPrefWidth(timeWidth);
        toTimeField.setMinWidth(timeWidth);
        toTimeField.setPrefWidth(timeWidth);

        presetToggleGroup = new ToggleGroup();
        preset10mBtn.setToggleGroup(presetToggleGroup);
        preset1hBtn.setToggleGroup(presetToggleGroup);
        preset24hBtn.setToggleGroup(presetToggleGroup);
        preset7dBtn.setToggleGroup(presetToggleGroup);

        // Если пользователь вручную меняет дату или время — снимаем подсветку с пресета
        Runnable clearPresetSelection = () -> {
            if (!isApplyingPreset && presetToggleGroup.getSelectedToggle() != null)
            {
                presetToggleGroup.getSelectedToggle().setSelected(false);
            }
        };

        double limitWidth = LayoutScale.scaled(65.0);
        recentLogsLimitField.setMinWidth(limitWidth);
        recentLogsLimitField.setPrefWidth(limitWidth);

        recentLogsLimitField.disableProperty().bind(includeRecentLogsCheck.selectedProperty().not());

        fromDatePicker.valueProperty().addListener((obs, o, n) -> clearPresetSelection.run());
        toDatePicker.valueProperty().addListener((obs, o, n) -> clearPresetSelection.run());
        fromTimeField.textProperty().addListener((obs, o, n) -> clearPresetSelection.run());
        toTimeField.textProperty().addListener((obs, o, n) -> clearPresetSelection.run());

        List<String> defaultRecipients = AppSettings.getEmailRecipients();
        if (defaultRecipients != null && !defaultRecipients.isEmpty())
        {
            recipientEmailField.setText(String.join(", ", defaultRecipients));
        }

        updateChartsHeader();
    }

    // Пресеты периода
    @FXML private void onPreset10mClick() { applyPresetMinutes(10, preset10mBtn); }
    @FXML private void onPreset1hClick() { applyPresetMinutes(60, preset1hBtn); }
    @FXML private void onPreset24hClick() { applyPresetMinutes(60 * 24, preset24hBtn); }
    @FXML private void onPreset7dClick() { applyPresetMinutes(60 * 24 * 7, preset7dBtn); }

    private void applyPresetMinutes(int minutes, ToggleButton activeBtn)
    {
        isApplyingPreset = true;
        try
        {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime start = now.minusMinutes(minutes);

            fromDatePicker.setValue(start.toLocalDate());
            fromTimeField.setText(start.toLocalTime().format(TIME_FMT));

            toDatePicker.setValue(now.toLocalDate());
            toTimeField.setText(now.toLocalTime().format(TIME_FMT));

            if (activeBtn != null)
            {
                activeBtn.setSelected(true);
            }
        }
        finally
        {
            isApplyingPreset = false;
        }
    }

    // УПРАВЛЕНИЕ СЛОТАМИ ГРАФИКОВ
    @FXML
    private void onAddChartSlotClick()
    {
        if (chartSlots.size() >= MAX_CHARTS) return;

        VBox card = new VBox(LayoutScale.scaled(8.0));
        card.getStyleClass().add("report-chart-slot");

        // Верхняя строка карточки: номер графика + кнопка удаления
        HBox topRow = new HBox(LayoutScale.scaled(8.0));
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label indexLabel = new Label("График #" + (chartSlots.size() + 1));
        indexLabel.getStyleClass().add("label-bold");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button removeBtn = new Button("✕ Убрать");
        removeBtn.getStyleClass().addAll("btn-danger", "btn-small");

        topRow.getChildren().addAll(indexLabel, spacer, removeBtn);

        // Вторая строка: выбор метрики и предела оси Y
        HBox controlsRow = new HBox(LayoutScale.scaled(8.0));
        controlsRow.setAlignment(Pos.CENTER_LEFT);

        ComboBox<PingMetric> metricCombo = new ComboBox<>();
        metricCombo.getStyleClass().add("styled-combo");
        metricCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(metricCombo, Priority.ALWAYS);

        List<PingMetric> availableMetrics = (server != null)
                ? PingMetric.forServer(server.address(), hasHardwareTag)
                : List.of(PingMetric.values());
        metricCombo.getItems().setAll(availableMetrics);

        // Выбираем следующую ещё не использованную метрику для удобства
        int nextIdx = Math.min(chartSlots.size(), availableMetrics.size() - 1);
        metricCombo.getSelectionModel().select(Math.max(0, nextIdx));

        ComboBox<String> yScaleCombo = new ComboBox<>();
        yScaleCombo.getStyleClass().add("styled-combo");
        yScaleCombo.setMinWidth(Region.USE_PREF_SIZE);

        updateYScaleCombo(yScaleCombo, metricCombo.getValue());
        metricCombo.setOnAction(e -> updateYScaleCombo(yScaleCombo, metricCombo.getValue()));

        controlsRow.getChildren().addAll(metricCombo, yScaleCombo);

        // Третья строка: опциональный комментарий к графику
        TextField noteField = new TextField();
        noteField.setPromptText("Подпись к графику в отчёте (необязательно)...");
        noteField.getStyleClass().add("styled-input");

        card.getChildren().addAll(topRow, controlsRow, noteField);

        ChartSlotRow slot = new ChartSlotRow(card, indexLabel, metricCombo, yScaleCombo, noteField);

        removeBtn.setOnAction(e -> {
            chartSlots.remove(slot);
            chartsSlotsContainer.getChildren().remove(card);
            renumberSlots();
            updateChartsHeader();
        });

        chartSlots.add(slot);
        chartsSlotsContainer.getChildren().add(card);
        updateChartsHeader();
    }

    private void renumberSlots()
    {
        for (int i = 0; i < chartSlots.size(); i++)
        {
            chartSlots.get(i).indexLabel.setText("График #" + (i + 1));
        }
    }

    private void updateChartsHeader()
    {
        chartsCountLabel.setText("Графики в отчёте (" + chartSlots.size() + " из " + MAX_CHARTS + "):");
        addChartSlotBtn.setDisable(chartSlots.size() >= MAX_CHARTS);
    }

    private void updateYScaleCombo(ComboBox<String> combo, PingMetric metric)
    {
        if (metric == null) return;
        combo.setDisable(false);

        switch (metric)
        {
            case HTTP_CODE -> {
                combo.getItems().setAll("Фикс: 0–600");
                combo.getSelectionModel().selectFirst();
                combo.setDisable(true);
            }
            case HW_CPU_USAGE, HW_RAM_USAGE -> {
                combo.getItems().setAll("Фикс: 0–100%");
                combo.getSelectionModel().selectFirst();
                combo.setDisable(true);
            }
            case DOWNLOAD_SPEED, HW_RX_SPEED, HW_TX_SPEED -> {
                combo.getItems().setAll("Ось Y: Авто", "Макс: 100 КБ/с", "Макс: 1024 КБ/с", "Макс: 10240 КБ/с");
                combo.getSelectionModel().selectFirst();
            }
            default -> {
                combo.getItems().setAll("Ось Y: Авто", "Макс: 0.5 с", "Макс: 1.0 с", "Макс: 3.0 с", "Макс: 10.0 с");
                combo.getSelectionModel().selectFirst();
            }
        }
    }

    // СБОРКА КОНФИГУРАЦИИ И ВАЛИДАЦИЯ
    private ReportConfig buildConfig()
    {
        LocalDate fromDate = fromDatePicker.getValue();
        LocalDate toDate = toDatePicker.getValue();
        if (fromDate == null || toDate == null)
        {
            throw new IllegalArgumentException("Укажите дату начала и окончания периода.");
        }

        LocalTime fromTime;
        LocalTime toTime;
        try
        {
            fromTime = LocalTime.parse(fromTimeField.getText().trim(), TIME_FMT);
            toTime = LocalTime.parse(toTimeField.getText().trim(), TIME_FMT);
        }
        catch (DateTimeParseException e)
        {
            throw new IllegalArgumentException("Время должно быть в формате ЧЧ:ММ (например, 09:30).");
        }

        LocalDateTime from = LocalDateTime.of(fromDate, fromTime);
        LocalDateTime to = LocalDateTime.of(toDate, toTime);
        if (!to.isAfter(from))
        {
            throw new IllegalArgumentException("Время окончания должно быть позже времени начала.");
        }

        if (!includeSummaryCheck.isSelected() && !includeIncidentsCheck.isSelected()
                    && !includeRecentLogsCheck.isSelected() && chartSlots.isEmpty())
        {
            throw new IllegalArgumentException("Выберите хотя бы один раздел или добавьте график для отчёта.");
        }

        List<ChartSpec> specs = new ArrayList<>();
        for (ChartSlotRow slot : chartSlots)
        {
            PingMetric metric = slot.metricCombo.getValue();
            String scaleStr = slot.yScaleCombo.getValue();
            Double yLimit = null;

            if (scaleStr != null && scaleStr.startsWith("Макс:"))
            {
                yLimit = Double.parseDouble(scaleStr.replaceAll("[^0-9.]", ""));
            }
            specs.add(new ChartSpec(metric, yLimit, slot.noteField.getText().trim()));
        }

        int logsLimit = 0;
        if (includeRecentLogsCheck.isSelected())
        {
            try
            {
                logsLimit = Integer.parseInt(recentLogsLimitField.getText().trim());
                if (logsLimit < 1 || logsLimit > 300)
                {
                    throw new IllegalArgumentException("Количество записей в журнале должно быть от 1 до 300.");
                }
            }
            catch (NumberFormatException e)
            {
                throw new IllegalArgumentException("Укажите целое число записей для журнала проверок.");
            }
        }
        
        return new ReportConfig(
            server,
            from,
            to,
            includeSummaryCheck.isSelected(),
            includeIncidentsCheck.isSelected(),
            logsLimit,
            specs
        );
    }
        
    // СОХРАНЕНИЕ ИЛИ ВЫХОД
    @FXML
    private void onSavePdfClick()
    {
        try
        {
            ReportConfig config = buildConfig();

            javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
            fileChooser.setTitle("Сохранить отчёт в PDF");
            String safeName = config.server().name().replaceAll("[^a-zA-Zа-яА-Я0-9_\\-]", "_");
            String dateTag = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"));
            fileChooser.setInitialFileName("Report_" + safeName + "_" + dateTag + ".pdf");
            fileChooser.getExtensionFilters().add(
                    new javafx.stage.FileChooser.ExtensionFilter("PDF документы (*.pdf)", "*.pdf")
            );

            Stage stage = (Stage) serverNameBadge.getScene().getWindow();
            File targetFile = fileChooser.showSaveDialog(stage);
            if (targetFile == null) return;

            savePdfBtn.setDisable(true);
            savePdfBtn.setText("Формирование...");

            int serverId = config.server().id();
            boolean needHardware = config.charts().stream().anyMatch(c -> c.metric().isHardware());

            // 1. В фоне читаем данные из файлов истории
            javafx.concurrent.Task<Void> loadTask = new javafx.concurrent.Task<>()
            {
                List<PingHistory.HistoryEntry> pings;
                List<PingHistory.HistoryEntry> incidents;
                List<HardwareHistory.HistoryEntry> hwEntries = List.of();

                @Override
                protected Void call() throws Exception
                {
                    pings = PingHistory.GetBetween(serverId, config.from(), config.to());
                    incidents = config.includeIncidents()
                            ? PingHistory.GetIncidentsBetween(serverId, config.from(), config.to())
                            : List.of();
                    if (needHardware)
                    {
                        hwEntries = HardwareHistory.GetBetween(serverId, config.from(), config.to());
                    }

                    // 2. Снимки графиков делаем в FX-потоке, затем пишем PDF
                    java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                    final Exception[] fxError = new Exception[1];

                    javafx.application.Platform.runLater(() -> {
                        try
                        {
                            var images = ReportGenerator.renderChartImages(config, pings, hwEntries);
                            ReportGenerator.writePdfFile(targetFile, config, database, pings, incidents, images);
                        }
                        catch (Exception ex)
                        {
                            fxError[0] = ex;
                        }
                        finally
                        {
                            latch.countDown();
                        }
                    });

                    latch.await();
                    if (fxError[0] != null) throw fxError[0];
                    return null;
                }
            };

            loadTask.setOnSucceeded(e -> {
                savePdfBtn.setDisable(false);
                savePdfBtn.setText("Сохранить PDF...");

                javafx.scene.control.Alert info = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
                info.setTitle("Отчёт готов");
                info.setHeaderText(null);
                info.setContentText("PDF-отчёт успешно сохранён:\n" + targetFile.getAbsolutePath());
                info.showAndWait();
            });

            loadTask.setOnFailed(e -> {
                savePdfBtn.setDisable(false);
                savePdfBtn.setText("Сохранить PDF...");
                Viewer.showErrorAlert("Ошибка формирования PDF", loadTask.getException().getMessage());
                loadTask.getException().printStackTrace();
            });

            new Thread(loadTask).start();
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка параметров отчёта", e.getMessage());
        }
    }
        
    @FXML
    private void onSendEmailClick()
    {
        try
        {
            var emailCfg = EmailClient.EmailConfig.fromSettings();
            if (!emailCfg.isComplete())
            {
                throw new IllegalArgumentException("Сначала заполните настройки SMTP-сервера (хост, порт, логин, пароль) в окне «Настройки».");
            }

            List<String> recipients = java.util.Arrays.stream(recipientEmailField.getText().split("[,;]"))
                    .map(String::strip)
                    .filter(s -> !s.isEmpty())
                    .toList();

            if (recipients.isEmpty() || recipients.stream().anyMatch(r -> !r.contains("@")))
            {
                throw new IllegalArgumentException("Введите корректный Email получателя (или несколько через запятую).");
            }

            ReportConfig config = buildConfig();

            sendEmailBtn.setDisable(true);
            sendEmailBtn.setText("Отправка...");

            int serverId = config.server().id();
            boolean needHardware = config.charts().stream().anyMatch(c -> c.metric().isHardware());

            javafx.concurrent.Task<Void> sendTask = new javafx.concurrent.Task<>()
            {
                @Override
                protected Void call() throws Exception
                {
                    List<PingHistory.HistoryEntry> pings = PingHistory.GetBetween(serverId, config.from(), config.to());
                    List<PingHistory.HistoryEntry> incidents = config.includeIncidents()
                            ? PingHistory.GetIncidentsBetween(serverId, config.from(), config.to())
                            : List.of();
                    List<HardwareHistory.HistoryEntry> hwEntries = needHardware
                            ? HardwareHistory.GetBetween(serverId, config.from(), config.to())
                            : List.of();

                    String safeName = config.server().name().replaceAll("[^a-zA-Zа-яА-Я0-9_\\-]", "_");
                    java.nio.file.Path tempPdf = java.nio.file.Files.createTempFile("Report_" + safeName + "_", ".pdf");

                    try
                    {
                        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                        final Exception[] fxError = new Exception[1];

                        javafx.application.Platform.runLater(() -> {
                            try
                            {
                                var images = ReportGenerator.renderChartImages(config, pings, hwEntries);
                                ReportGenerator.writePdfFile(tempPdf.toFile(), config, database, pings, incidents, images);
                            }
                            catch (Exception ex)
                            {
                                fxError[0] = ex;
                            }
                            finally
                            {
                                latch.countDown();
                            }
                        });

                        latch.await();
                        if (fxError[0] != null) throw fxError[0];

                        // Отправляем письмо с прикреплённым PDF через EmailClient
                        EmailClient client = new EmailClient(emailCfg);
                        String subject = "Отчёт о работе сервиса: " + config.server().name();
                        String body = String.format(
                                "Подробный отчёт о работоспособности сервиса «%s» (%s) за период с %s по %s находится во вложении.",
                                config.server().name(),
                                config.server().address(),
                                config.from().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")),
                                config.to().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
                        );

                        EmailClient.SendResult res = client.send(recipients, subject, body, tempPdf);
                        if (!res.success())
                        {
                            throw new RuntimeException(res.error());
                        }
                    }
                    finally
                    {
                        java.nio.file.Files.deleteIfExists(tempPdf);
                    }
                    return null;
                }
            };

            sendTask.setOnSucceeded(e -> {
                sendEmailBtn.setDisable(false);
                sendEmailBtn.setText("Отправить на почту");

                javafx.scene.control.Alert info = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION);
                info.setTitle("Отчёт отправлен");
                info.setHeaderText(null);
                info.setContentText("PDF-отчёт успешно отправлен на адрес:\n" + String.join(", ", recipients));
                info.showAndWait();
            });

            sendTask.setOnFailed(e -> {
                sendEmailBtn.setDisable(false);
                sendEmailBtn.setText("Отправить на почту");
                Viewer.showErrorAlert("Ошибка отправки письма", sendTask.getException().getMessage());
                sendTask.getException().printStackTrace();
            });

            new Thread(sendTask).start();
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка отправки", e.getMessage());
        }
    }
        
    @FXML
    private void onCancelClick()
    {
        Stage stage = (Stage) serverNameBadge.getScene().getWindow();
        stage.close();
    }
}