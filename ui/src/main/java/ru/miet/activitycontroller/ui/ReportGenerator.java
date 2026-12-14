package ru.miet.activitycontroller.ui;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Transform;
import javafx.util.StringConverter;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.Database.ServerResult;
import ru.miet.activitycontroller.core.Database.Tag;
import ru.miet.activitycontroller.core.HardwareHistory;
import ru.miet.activitycontroller.core.HttpPingResult;
import ru.miet.activitycontroller.core.PingHistory;
import ru.miet.activitycontroller.core.PingResult;
import ru.miet.activitycontroller.core.ServerStatus;
import ru.miet.activitycontroller.core.TcpPingResult;
import ru.miet.activitycontroller.ui.ReportBuilderController.ChartSpec;
import ru.miet.activitycontroller.ui.ReportBuilderController.ReportConfig;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class ReportGenerator
{
    // Форматтеры
    private static final DateTimeFormatter FULL_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");
    private static final DateTimeFormatter SHORT_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm");
    private static final int MAX_RENDER_POINTS = 350;

    // Цвета оформления документа
    private static final Color HEADER_BG = new Color(35, 40, 83);
    private static final Color SUBHEADER_BG = new Color(235, 238, 245);
    private static final Color ZEBRA_BG = new Color(248, 249, 251);
    private static final Color BORDER_GRAY = new Color(210, 214, 220);

    // Картинка графика
    public record PreparedChartImage(String title, String comment, byte[] pngBytes) {}

    // Рендерит снимки графиков из заранее загруженных данных (вызывается в FX-потоке)
    public static List<PreparedChartImage> renderChartImages(
            ReportConfig config,
            List<PingHistory.HistoryEntry> pingEntries,
            List<HardwareHistory.HistoryEntry> hwEntries) throws Exception
    {
        List<PreparedChartImage> result = new ArrayList<>();
        if (config.charts().isEmpty()) return result;

        long fromMillis = config.from().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long toMillis = config.to().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        // Проходимся по каждому графику из конфига
        for (ChartSpec spec : config.charts())
        {
            LineChart<Number, Number> chart = buildOffscreenChart(spec, fromMillis, toMillis, pingEntries, hwEntries);

            // Оборачиваем в скрытую сцену со светлым фоном для корректной отрисовки CSS
            VBox container = new VBox(chart);
            container.setStyle("-fx-background-color: #ffffff; -fx-padding: 8;");
            Scene offscreenScene = new Scene(container, 920, 280);
            chart.applyCss();
            chart.layout();

            // Делаем снимок в 2x разрешении для высокой чёткости в PDF
            SnapshotParameters params = new SnapshotParameters();
            params.setTransform(Transform.scale(2.0, 2.0));
            WritableImage fxImage = container.snapshot(params, null);

            // Сохраняем изображение
            BufferedImage buffered = SwingFXUtils.fromFXImage(fxImage, null);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(buffered, "png", baos);

            result.add(new PreparedChartImage(spec.metric().toString(), spec.comment(), baos.toByteArray()));
        }

        return result;
    }

    // Собирает готовый PDF-файл (можно вызывать в фоновом потоке)
    public static void writePdfFile(
            File targetFile,
            ReportConfig config,
            Database database,
            List<PingHistory.HistoryEntry> pingEntries,
            List<PingHistory.HistoryEntry> incidents,
            List<PreparedChartImage> chartImages) throws Exception
    {
        // Задаем шрифты
        BaseFont baseFont = loadCyrillicBaseFont();
        Font titleFont = new Font(baseFont, 18, Font.BOLD, HEADER_BG);
        Font sectionFont = new Font(baseFont, 13, Font.BOLD, HEADER_BG);
        Font tableHeaderFont = new Font(baseFont, 9.5f, Font.BOLD, Color.WHITE);
        Font boldFont = new Font(baseFont, 10, Font.BOLD, Color.DARK_GRAY);
        Font regularFont = new Font(baseFont, 9.5f, Font.NORMAL, Color.BLACK);
        Font mutedFont = new Font(baseFont, 8.5f, Font.ITALIC, Color.GRAY);

        // Создаем документ
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        PdfWriter.getInstance(document, new FileOutputStream(targetFile));
        document.open();

        ServerResult server = config.server();

        // ШАПКА ОТЧЁТА
        Paragraph title = new Paragraph("ОТЧЁТ О РАБОТОСПОСОБНОСТИ СЕРВИСА", titleFont);
        title.setSpacingAfter(4);
        document.add(title);

        String periodText = String.format("Сервис: %s   |   Период: %s — %s   |   Сформирован: %s",
                server.name(),
                config.from().format(FULL_FMT),
                config.to().format(FULL_FMT),
                LocalDateTime.now().format(FULL_FMT));
        Paragraph subtitle = new Paragraph(periodText, mutedFont);
        subtitle.setSpacingAfter(14);
        document.add(subtitle);

        // РАЗДЕЛ 1: ОБЩАЯ СВОДКА
        if (config.includeSummary())
        {
            document.add(createSectionTitle("1. Общая сводка и показатели за период", sectionFont));

            String tagsStr = "нет";
            if (database != null)
            {
                try
                {
                    List<Tag> tags = database.getTagsForServer(server.id());
                    if (!tags.isEmpty())
                    {
                        tagsStr = tags.stream().map(Tag::name).collect(Collectors.joining(", "));
                    }
                }
                catch (Exception ignored) {}
            }

            Double uptime = PingHistory.Uptime(pingEntries);
            String uptimeStr = uptime != null ? String.format(Locale.US, "%.2f%%", uptime) : "нет данных";

            double sumTotal = 0, minTotal = Double.MAX_VALUE, maxTotal = 0;
            for (var entry : pingEntries)
            {
                double t = entry.ping().totalTime();
                sumTotal += t;
                if (t < minTotal) minTotal = t;
                if (t > maxTotal) maxTotal = t;
            }
            String avgStr = !pingEntries.isEmpty()
                    ? String.format(Locale.US, "%.3f с (мин: %.3f с / макс: %.3f с)",
                    sumTotal / pingEntries.size(), minTotal, maxTotal)
                    : "нет данных";

            PdfPTable summaryTable = new PdfPTable(new float[]{1.2f, 2.8f});
            summaryTable.setWidthPercentage(100);
            summaryTable.setSpacingAfter(14);

            addKeyValueRow(summaryTable, "Название сервиса", server.name(), boldFont, regularFont);
            addKeyValueRow(summaryTable, "Адрес проверки", server.address(), boldFont, regularFont);
            addKeyValueRow(summaryTable, "Текущий статус", server.status().name() + " (" + UiUtilities.getStatusText(server.status()) + ")", boldFont, regularFont);
            addKeyValueRow(summaryTable, "Назначенные теги", tagsStr, boldFont, regularFont);
            addKeyValueRow(summaryTable, "Всего проверок за период", String.valueOf(pingEntries.size()), boldFont, regularFont);
            addKeyValueRow(summaryTable, "Стабильность (Uptime)", uptimeStr, boldFont, regularFont);
            addKeyValueRow(summaryTable, "Время ответа (среднее)", avgStr, boldFont, regularFont);

            if (server.notes() != null && !server.notes().isBlank())
            {
                addKeyValueRow(summaryTable, "Заметки администратора", server.notes(), boldFont, regularFont);
            }

            document.add(summaryTable);
        }

        // РАЗДЕЛ 2: ГРАФИКИ АКТИВНОСТИ
        if (!chartImages.isEmpty())
        {
            document.add(createSectionTitle("2. Графики динамики показателей", sectionFont));

            PdfPTable chartsGrid = new PdfPTable(1);
            chartsGrid.setWidthPercentage(100);
            chartsGrid.setSpacingAfter(14);

            for (PreparedChartImage imgData : chartImages)
            {
                PdfPCell cell = new PdfPCell();
                cell.setBorderColor(BORDER_GRAY);
                cell.setPadding(8);

                Paragraph chartTitle = new Paragraph(imgData.title(), boldFont);
                chartTitle.setSpacingAfter(4);
                cell.addElement(chartTitle);

                Image pdfImg = Image.getInstance(imgData.pngBytes());
                pdfImg.scaleToFit(505, 165);
                pdfImg.setAlignment(Element.ALIGN_CENTER);
                cell.addElement(pdfImg);

                if (imgData.comment() != null && !imgData.comment().isBlank())
                {
                    Paragraph note = new Paragraph(imgData.comment(), mutedFont);
                    note.setSpacingBefore(4);
                    cell.addElement(note);
                }

                chartsGrid.addCell(cell);
            }

            document.add(chartsGrid);
        }

        // РАЗДЕЛ 3: ТАБЛИЦА ИНЦИДЕНТОВ (ERROR / WARNING)
        if (config.includeIncidents())
        {
            document.add(createSectionTitle("3. Журнал сбоев и деградаций (" + incidents.size() + ")", sectionFont));
            if (incidents.isEmpty())
            {
                Paragraph okNote = new Paragraph("За выбранный период сбоев и превышений порога времени ответа не зафиксировано.", regularFont);
                okNote.setSpacingAfter(12);
                document.add(okNote);
            }
            else
            {
                PdfPTable incTable = new PdfPTable(new float[]{1.4f, 0.9f, 1.0f, 2.2f});
                incTable.setWidthPercentage(100);
                incTable.setHeaderRows(1);
                incTable.setSpacingAfter(14);
                addHeaderCells(incTable, tableHeaderFont, "Время", "Статус", "Время ответа", "Причина / Код");
            
                // Показываем до 100 последних инцидентов, чтобы не раздувать PDF
                int startIdx = Math.max(0, incidents.size() - 100);
                for (int i = incidents.size() - 1; i >= startIdx; i--)
                {
                    var entry = incidents.get(i);
                    PingResult ping = entry.ping();
                    ServerStatus st = ServerStatus.DetermineServerStatus(ping);
                    String reason = formatPingReason(ping);
                    Color rowBg = (i % 2 == 0) ? ZEBRA_BG : Color.WHITE;
                    addDataRow(incTable, regularFont, rowBg,
                    entry.timestamp().format(FULL_FMT),
                    st.name(),
                    String.format(Locale.US, "%.3f с", ping.totalTime()), reason);
                }
                document.add(incTable);
            }
        }

        // РАЗДЕЛ 4: ЖУРНАЛ ПОСЛЕДНИХ ПРОВЕРОК
        if (config.recentLogsLimit() > 0)
        {
            document.add(createSectionTitle("4. Последние проверки за период (до " + config.recentLogsLimit() + ")", sectionFont));
            if (pingEntries.isEmpty())
            {
                document.add(new Paragraph("Записей проверок за выбранный период нет.", regularFont));
            }
            else
            {
                PdfPTable logTable = new PdfPTable(new float[]{1.4f, 0.8f, 0.9f, 0.9f, 1.5f});
                logTable.setWidthPercentage(100);
                logTable.setHeaderRows(1);
                addHeaderCells(logTable, tableHeaderFont, "Время", "Статус", "TTFB / Отклик", "Общее время", "Детали");
                int startIdx = Math.max(0, pingEntries.size() - config.recentLogsLimit());
                for (int i = pingEntries.size() - 1; i >= startIdx; i--)
                {
                    var entry = pingEntries.get(i);
                    PingResult ping = entry.ping();
                    ServerStatus st = ServerStatus.DetermineServerStatus(ping);
                    Color rowBg = (i % 2 == 0) ? ZEBRA_BG : Color.WHITE;
                    addDataRow(logTable, regularFont, rowBg,
                    entry.timestamp().format(FULL_FMT),
                    st.name(),
                    String.format(Locale.US, "%.3f с", ping.responseTime()),
                    String.format(Locale.US, "%.3f с", ping.totalTime()),
                    formatPingReason(ping));
                }
                document.add(logTable);
            }
        }
        document.close();
    }

    // Построение чистого светлого графика для снимка
    private static LineChart<Number, Number> buildOffscreenChart(
            ChartSpec spec,
            long fromMillis,
            long toMillis,
            List<PingHistory.HistoryEntry> pingEntries,
            List<HardwareHistory.HistoryEntry> hwEntries)
    {
        NumberAxis xAxis = new NumberAxis(fromMillis, toMillis, Math.max(1, (toMillis - fromMillis) / 5.0));
        xAxis.setAutoRanging(false);
        xAxis.setForceZeroInRange(false);
        xAxis.setTickLabelFormatter(new StringConverter<>()
        {
            @Override
            public String toString(Number millis)
            {
                LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis.longValue()), ZoneId.systemDefault());
                return t.format(SHORT_FMT);
            }
            
            @Override
            public Number fromString(String s) { return 0; }
        });
        
        NumberAxis yAxis = new NumberAxis();
        yAxis.setForceZeroInRange(true);
        PingMetric metric = spec.metric();

        if (metric == PingMetric.HTTP_CODE)
        {
            yAxis.setAutoRanging(false);
            yAxis.setLowerBound(0);
            yAxis.setUpperBound(600);
            yAxis.setTickUnit(100);
        }
        else if (metric == PingMetric.HW_CPU_USAGE || metric == PingMetric.HW_RAM_USAGE)
        {
            yAxis.setAutoRanging(false);
            yAxis.setLowerBound(0);
            yAxis.setUpperBound(100);
            yAxis.setTickUnit(20);
        }
        else if (spec.yMaxLimit() != null && spec.yMaxLimit() > 0)
        {
            yAxis.setAutoRanging(false);
            yAxis.setLowerBound(0);
            yAxis.setUpperBound(spec.yMaxLimit());
            yAxis.setTickUnit(spec.yMaxLimit() / 5.0);
        }
        else
        {
            yAxis.setAutoRanging(true);
        }
        
        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setCreateSymbols(false);
        chart.setLegendVisible(false);
        long maxGapMillis = TimeUnit.SECONDS.toMillis(60);
        if (metric.isHardware())
        {
            populateHardwareSeries(chart, hwEntries, metric, maxGapMillis);
        }
        else
        {
            populatePingSeries(chart, pingEntries, metric, maxGapMillis);
        }

        // Красим все серии в единый фирменный синий цвет для печати
        for (var series : chart.getData())
        {
            if (series.getNode() != null)
            {
                series.getNode().setStyle("-fx-stroke: #3652a1; -fx-stroke-width: 2px;");
            }
        }
        return chart;
    }

    private static void populatePingSeries(
            LineChart<Number, Number> chart,
            List<PingHistory.HistoryEntry> entries,
            PingMetric metric,
            long maxGapMillis)
    {
        if (entries == null || entries.isEmpty()) return;

        List<List<PingHistory.HistoryEntry>> segments = new ArrayList<>();
        List<PingHistory.HistoryEntry> cur = new ArrayList<>();
        long prev = -1;
        for (var e : entries)
        {
            long ms = e.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (prev != -1 && (ms - prev) > maxGapMillis)
            {
                segments.add(cur);
                cur = new ArrayList<>();
            }
            cur.add(e);
            prev = ms;
        }

        if (!cur.isEmpty()) segments.add(cur);
        int total = entries.size();
        for (var seg : segments)
        {
            int allowed = Math.max(2, (int) Math.round(((double) seg.size() / total) * MAX_RENDER_POINTS));
            XYChart.Series<Number, Number> series = new XYChart.Series<>();
            if (seg.size() <= allowed)
            {
                for (var e : seg)
                {
                    long ms = e.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    series.getData().add(new XYChart.Data<>(ms, metric.extract(e.ping())));
                }
            }
            else
            {
                double bucket = (double) seg.size() / allowed;
                for (int i = 0; i < allowed; i++)
                {
                    int s = (int) (i * bucket);
                    int end = Math.min(seg.size(), (int) ((i + 1) * bucket));
                    if (s >= end) continue;
                    double sumV = 0;
                    long sumT = 0;

                    for (int j = s; j < end; j++)
                    {
                        sumV += metric.extract(seg.get(j).ping());
                        sumT += seg.get(j).timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    }
                    series.getData().add(new XYChart.Data<>(sumT / (end - s), sumV / (end - s)));
                }
            }
            chart.getData().add(series);
        }
    }

    private static void populateHardwareSeries(
            LineChart<Number, Number> chart,
            List<HardwareHistory.HistoryEntry> entries,
            PingMetric metric,
            long maxGapMillis)
    {
        if (entries == null || entries.isEmpty()) return;

        List<List<HardwareHistory.HistoryEntry>> segments = new ArrayList<>();
        List<HardwareHistory.HistoryEntry> cur = new ArrayList<>();
        long prev = -1;
        for (var e : entries)
        {
            long ms = e.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (!e.hardware().success() || (prev != -1 && (ms - prev) > maxGapMillis))
            {
                if (!cur.isEmpty())
                {
                    segments.add(cur);
                    cur = new ArrayList<>();
                }
                if (!e.hardware().success())
                {
                    prev = ms;
                    continue;
                }
            }
            cur.add(e);
            prev = ms;
        }

        if (!cur.isEmpty()) segments.add(cur);
        int total = Math.max(1, entries.size());
        for (var seg : segments)
        {
            int allowed = Math.max(2, (int) Math.round(((double) seg.size() / total) * MAX_RENDER_POINTS));
            XYChart.Series<Number, Number> series = new XYChart.Series<>();
            if (seg.size() <= allowed)
            {
                for (var e : seg)
                {
                    long ms = e.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    series.getData().add(new XYChart.Data<>(ms, metric.extractHardware(e.hardware())));
                }
            }
            else
            {
                double bucket = (double) seg.size() / allowed;
                for (int i = 0; i < allowed; i++)
                {
                    int s = (int) (i * bucket);
                    int end = Math.min(seg.size(), (int) ((i + 1) * bucket));
                    if (s >= end) continue;
                    double sumV = 0;
                    long sumT = 0;

                    for (int j = s; j < end; j++)
                    {
                        sumV += metric.extractHardware(seg.get(j).hardware());
                        sumT += seg.get(j).timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    }
                    series.getData().add(new XYChart.Data<>(sumT / (end - s), sumV / (end - s)));
                }
            }
            chart.getData().add(series);
        }
    }

    // --- Вспомогательные методы для таблиц и шрифтов PDF ---
    private static BaseFont loadCyrillicBaseFont() throws Exception
    {
        String resourcePath = "/ru/miet/activitycontroller/fonts/DejaVuSans.ttf";
        try (var is = ReportGenerator.class.getResourceAsStream(resourcePath))
        {
            if (is != null)
            {
                byte[] fontBytes = is.readAllBytes();
                return BaseFont.createFont("DejaVuSans.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, fontBytes, null);
            }
        }

        // Запасной поиск в системе, если файл в resources не найден
        String[] candidatePaths = {
                "C:\\Windows\\Fonts\\arial.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/TTF/DejaVuSans.ttf",
                "/usr/share/fonts/dejavu-sans-fonts/DejaVuSans.ttf"
        };

        for (String path : candidatePaths)
        {
            if (Files.isRegularFile(Path.of(path)))
            {
                return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            }
        }

        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
    }

    private static Paragraph createSectionTitle(String text, Font font)
    {
        Paragraph p = new Paragraph(text, font);
        p.setSpacingBefore(6);
        p.setSpacingAfter(8);
        return p;
    }

    private static void addKeyValueRow(PdfPTable table, String key, String value, Font keyFont, Font valFont)
    {
        PdfPCell kCell = new PdfPCell(new Phrase(key, keyFont));
        kCell.setBackgroundColor(SUBHEADER_BG);
        kCell.setBorderColor(BORDER_GRAY);
        kCell.setPadding(6);
        PdfPCell vCell = new PdfPCell(new Phrase(value != null ? value : "—", valFont));
        vCell.setBorderColor(BORDER_GRAY);
        vCell.setPadding(6);
        table.addCell(kCell);
        table.addCell(vCell);
    }

    private static void addHeaderCells(PdfPTable table, Font font, String... headers)
    {
        for (String h : headers)
        {
            PdfPCell cell = new PdfPCell(new Phrase(h, font));
            cell.setBackgroundColor(HEADER_BG);
            cell.setBorderColor(HEADER_BG);
            cell.setPadding(6);
            table.addCell(cell);
        }
    }

    private static void addDataRow(PdfPTable table, Font font, Color bg, String... values)
    {
        for (String val : values)
        {
            PdfPCell cell = new PdfPCell(new Phrase(val != null ? val : "—", font));
            cell.setBackgroundColor(bg);
            cell.setBorderColor(BORDER_GRAY);
            cell.setPadding(5);
            table.addCell(cell);
        }
    }

    private static String formatPingReason(PingResult ping)
    {
        if (ping instanceof HttpPingResult http)
        {
            if (http.error() == null) return "HTTP " + http.httpCode() + " OK";
            return http.error().name() + (http.httpCode() > 0 ? " (HTTP " + http.httpCode() + ")" : "");
        }
        if (ping instanceof TcpPingResult tcp)
        {
            return tcp.error() == null ? "TCP порт открыт" : tcp.error().name();
        }

        return ping.error() != null ? ping.error().name() : "OK";
    }
}