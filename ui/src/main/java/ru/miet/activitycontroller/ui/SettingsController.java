package ru.miet.activitycontroller.ui;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.scene.control.PasswordField;
import ru.miet.activitycontroller.core.EmailClient;
import java.util.Arrays;
import ru.miet.activitycontroller.core.AppSettings;
import ru.miet.activitycontroller.core.ChartRange;
import ru.miet.activitycontroller.core.Database;

public class SettingsController
{
    // FXML поля
    @FXML private HBox switchThemeBox;
    @FXML private Label switchThemeLabel;
    @FXML private ToggleButton themeSwitch;
    @FXML private Button saveButton;
    @FXML private TextField warningThresholdField;
    @FXML private Label rangesTitleLabel;
    @FXML private FlowPane rangesFlowPane;
    @FXML private ComboBox<String> pollingIntervalCombo;
    @FXML private VBox userTagsContainer;

    @FXML private TextField emailHostField;
    @FXML private TextField emailPortField;
    @FXML private ComboBox<EmailClient.Security> emailSecurityCombo;
    @FXML private TextField emailUsernameField;
    @FXML private PasswordField emailPasswordField;
    @FXML private TextField emailFromField;
    @FXML private TextField emailRecipientsField;
    @FXML private TextField emailPasswordTextField;
    @FXML private Button togglePasswordVisibilityBtn;

    // Флаг темной темы
    private boolean initialDarkTheme;
    private Database database;
    private boolean tagsModified = false;
    private boolean isPasswordRevealed = false;

    private final Map<ToggleButton, ChartRange> rangeButtons = new LinkedHashMap<>();

    public boolean areTagsModified()
    {
        return tagsModified;
    }

    // ИНИЦИАЛИЗАЦИЯ
    public void setDependencies(Database database)
    {
        this.database = database;
        loadUserTags();
    }
    @FXML
    public void initialize()
    {
        initialDarkTheme = ThemeManager.isDarkTheme();
        themeSwitch.setSelected(initialDarkTheme);
        updateSwitchVisuals(initialDarkTheme);
        initRangeSelector();
        warningThresholdField.setText(String.valueOf(AppSettings.getWarningThresholdSec()));
        initPollingIntervalSelector();
        initEmailSettings();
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

            // Сохраняем промежутки
            List<ChartRange> selectedRanges = rangeButtons.entrySet().stream()
            .filter(entry -> entry.getKey().isSelected())
            .map(Map.Entry::getValue)
            .toList();

            if (selectedRanges.size() != 4)
            {
                throw new IllegalArgumentException("Необходимо выбрать ровно 4 временных промежутка для графика.");
            }

            AppSettings.setChartRanges(selectedRanges);

            // Сохраняем порог WARNING
            AppSettings.setWarningThresholdSec(threshold);

            String selectedInterval = pollingIntervalCombo.getValue();
            if (selectedInterval != null)
            {
                int intervalSec = Integer.parseInt(selectedInterval.replaceAll("[^0-9]", ""));
                AppSettings.setPollingIntervalSec(intervalSec);
            }

            // Сохраняем настройки SMTP и получателей
            int port = 587;
            String rawPort = emailPortField.getText().trim();
            if (!rawPort.isEmpty())
            {
                try
                {
                    port = Integer.parseInt(rawPort);
                }
                catch (NumberFormatException e)
                {
                    throw new IllegalArgumentException("Порт SMTP должен быть целым числом (например, 587 или 465).");
                }
            }

            AppSettings.setEmailHost(emailHostField.getText());
            AppSettings.setEmailPort(port);
            if (emailSecurityCombo.getValue() != null)
            {
                AppSettings.setEmailSecurity(emailSecurityCombo.getValue());
            }
            AppSettings.setEmailUsername(emailUsernameField.getText());
            AppSettings.setEmailPassword(emailPasswordField.getText());

            // Если поле From оставили пустым, но вписали логин с @ — подставим логин автоматически
            String fromAddr = emailFromField.getText().trim();
            String userAddr = emailUsernameField.getText().trim();
            if (fromAddr.isEmpty() && userAddr.contains("@"))
            {
                fromAddr = userAddr;
            }
            AppSettings.setEmailFrom(fromAddr);

            List<String> recipients = Arrays.stream(emailRecipientsField.getText().split("[,;]"))
                    .map(String::strip)
                    .filter(s -> !s.isEmpty())
                    .toList();
            AppSettings.setEmailRecipients(recipients);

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

    private void onRenameTagClick(Database.Tag tag)
    {
        javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog(tag.name());
        dialog.setTitle("Переименование тега");
        dialog.setHeaderText(null);
        dialog.setContentText("Новое название тега:");

        dialog.showAndWait().ifPresent(rawName -> {
            String newName = rawName.trim();
            if (newName.isEmpty() || newName.equals(tag.name()))
            {
                return;
            }

            try
            {
                database.renameTag(tag.id(), newName);
                tagsModified = true;
                loadUserTags();
            }
            catch (Exception e)
            {
                Viewer.showErrorAlert("Ошибка переименования", "Не удалось переименовать тег (возможно, такое имя уже занято).");
            }
        });
    }

    private void onDeleteTagClick(Database.Tag tag)
    {
        try
        {
            // Считаем, на скольких серверах сейчас используется этот тег
            int usageCount = 0;
            for (Database.ServerResult s : database.getServers())
            {
                boolean hasThisTag = database.getTagsForServer(s.id()).stream()
                        .anyMatch(t -> t.id() == tag.id());
                if (hasThisTag)
                {
                    usageCount++;
                }
            }

            javafx.scene.control.Alert confirm = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Удаление тега");
            confirm.setHeaderText("Удалить тег «" + tag.name() + "»?");

            if (usageCount > 0)
            {
                confirm.setContentText("Внимание: этот тег сейчас используется на " + usageCount
                        + " серв. При удалении он автоматически пропадёт у всех этих серверов.");
            }
            else
            {
                confirm.setContentText("Этот тег сейчас не привязан ни к одному серверу.");
            }

            var result = confirm.showAndWait();
            if (result.isPresent() && result.get() == javafx.scene.control.ButtonType.OK)
            {
                database.deleteTag(tag.id());
                tagsModified = true;
                loadUserTags();
            }
        }
        catch (Exception e)
        {
            Viewer.showErrorAlert("Ошибка удаления", "Не удалось удалить тег:\n" + e.getMessage());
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

    private void initRangeSelector()
    {
        rangesFlowPane.setHgap(LayoutScale.scaled(8.0));
        rangesFlowPane.setVgap(LayoutScale.scaled(8.0));

        List<ChartRange> activeRanges = AppSettings.getChartRanges();

        for (ChartRange range : ChartRange.values())
        {
            ToggleButton chip = new ToggleButton(range.getLabel());
            chip.getStyleClass().add("tag-chip");
            chip.setSelected(activeRanges.contains(range));

            chip.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                updateRangeChipsState();
            });

            rangeButtons.put(chip, range);
            rangesFlowPane.getChildren().add(chip);
        }

        updateRangeChipsState();
    }

    private void updateRangeChipsState()
    {
        long selectedCount = rangeButtons.keySet().stream().filter(ToggleButton::isSelected).count();
        rangesTitleLabel.setText("Промежутки на графике (выбрано " + selectedCount + " из 4):");

        // Если выбрано 4 — блокируем остальные, чтобы нельзя было выбрать лишний
        boolean limitReached = selectedCount >= 4;
        for (ToggleButton btn : rangeButtons.keySet())
        {
            if (!btn.isSelected())
            {
                btn.setDisable(limitReached);
            }
        }
    }

    private void initPollingIntervalSelector()
    {
        pollingIntervalCombo.getItems().setAll(
                "5 сек",
                "10 сек",
                "15 сек",
                "30 сек",
                "60 сек"
        );

        int currentSec = AppSettings.getPollingIntervalSec();
        String targetLabel = currentSec + " сек";
        if (pollingIntervalCombo.getItems().contains(targetLabel))
        {
            pollingIntervalCombo.setValue(targetLabel);
        }
        else
        {
            pollingIntervalCombo.setValue("5 сек");
        }
    }

    private void loadUserTags()
    {
        if (database == null || userTagsContainer == null) return;

        userTagsContainer.getChildren().clear();

        try
        {
            List<Database.Tag> userTags = database.getTags().stream()
                    .filter(t -> !t.isSystem())
                    .toList();

            if (userTags.isEmpty())
            {
                Label emptyLabel = new Label("Пользовательских тегов пока нет");
                emptyLabel.getStyleClass().add("label-regular");
                emptyLabel.setOpacity(0.6);
                userTagsContainer.getChildren().add(emptyLabel);
                return;
            }

            for (Database.Tag tag : userTags)
            {
                HBox row = new HBox(LayoutScale.scaled(8.0));
                row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                row.getStyleClass().add("server-row");

                Label nameLabel = new Label(tag.name());
                nameLabel.getStyleClass().add("server-row-name");
                nameLabel.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(nameLabel, javafx.scene.layout.Priority.ALWAYS);

                Button renameBtn = new Button("Изменить");
                renameBtn.getStyleClass().addAll("btn-secondary", "btn-small");
                renameBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
                renameBtn.setOnAction(e -> onRenameTagClick(tag));

                Button deleteBtn = new Button("Удалить");
                deleteBtn.getStyleClass().addAll("btn-danger", "btn-small");
                deleteBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
                deleteBtn.setOnAction(e -> onDeleteTagClick(tag));

                row.getChildren().addAll(nameLabel, renameBtn, deleteBtn);
                userTagsContainer.getChildren().add(row);
            }
        }
        catch (Exception e)
        {
            System.err.println("Ошибка загрузки пользовательских тегов: " + e.getMessage());
        }
    }

    private void initEmailSettings()
    {
        double portWidth = LayoutScale.scaled(80.0);
        emailPortField.setMinWidth(portWidth);
        emailPortField.setPrefWidth(portWidth);

        emailSecurityCombo.getItems().setAll(EmailClient.Security.values());
        emailSecurityCombo.setValue(AppSettings.getEmailSecurity());

        emailHostField.setText(AppSettings.getEmailHost());
        emailPortField.setText(String.valueOf(AppSettings.getEmailPort()));
        emailUsernameField.setText(AppSettings.getEmailUsername());
        emailPasswordField.setText(AppSettings.getEmailPassword());
        emailPasswordTextField.textProperty().bindBidirectional(emailPasswordField.textProperty());
        emailFromField.setText(AppSettings.getEmailFrom());
        emailRecipientsField.setText(String.join(", ", AppSettings.getEmailRecipients()));
    }

    @FXML
    private void onTogglePasswordVisibilityClick()
    {
        isPasswordRevealed = !isPasswordRevealed;

        emailPasswordTextField.setVisible(isPasswordRevealed);
        emailPasswordTextField.setManaged(isPasswordRevealed);

        emailPasswordField.setVisible(!isPasswordRevealed);
        emailPasswordField.setManaged(!isPasswordRevealed);

        if (isPasswordRevealed)
        {
            if (!togglePasswordVisibilityBtn.getStyleClass().contains("eye-btn-active"))
            {
                togglePasswordVisibilityBtn.getStyleClass().add("eye-btn-active");
            }
        }
        else
        {
            togglePasswordVisibilityBtn.getStyleClass().remove("eye-btn-active");
        }
    }
}
