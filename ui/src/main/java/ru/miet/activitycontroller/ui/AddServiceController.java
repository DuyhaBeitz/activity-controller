package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.Database.Tag;
import ru.miet.activitycontroller.core.ServerStatus;
import ru.miet.activitycontroller.core.SystemTag;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AddServiceController
{
    // FXML поля (кнопки и поля ввода)
    @FXML private TextField nameField;
    @FXML private TextField latField;
    @FXML private TextField lngField;
    @FXML private TextField addressField;
    @FXML private FlowPane tagsFlowPane;
    @FXML private TextField newTagField;
    @FXML private TextArea notesArea;
    

    // Остальные поля
    private boolean isOpenedFromList = false;
    private Database database;
    private MapController mapController;
    private final Map<ToggleButton, Tag> tagChips = new HashMap<>();

    // ЗАВИСИМОСТИ
    public void setDependencies(Database database, MapController mapController)
    {
        this.database = database;
        this.mapController = mapController;
        loadAvailableTags();
    }

    public void setOpenedFromList(boolean openedFromList)
    {
        this.isOpenedFromList = openedFromList;
    }

    // ТЕГИ
    private void loadAvailableTags()
    {
        if (database == null || tagsFlowPane == null) return;

        tagsFlowPane.getChildren().clear();
        tagChips.clear();

        try
        {
            List<Tag> tags = database.getTags();
            for (Tag tag : tags)
            {
                // Системный тег SHOW_ON_MAP включаем по умолчанию
                boolean defaultSelected = SystemTag.SHOW_ON_MAP.key().equals(tag.key());
                addTagChipToUi(tag, defaultSelected);
            }
        }
        catch (SQLException e)
        {
            System.err.println("Не удалось загрузить теги: " + e.getMessage());
        }
    }

    private void addTagChipToUi(Tag tag, boolean selected)
    {
        ToggleButton chip = new ToggleButton(tag.name());
        chip.setSelected(selected);
        chip.getStyleClass().add("tag-chip");
        if (tag.isSystem())
        {
            chip.getStyleClass().add("tag-chip-system");
        }

        tagChips.put(chip, tag);
        tagsFlowPane.getChildren().add(chip);
    }

    // ОБРАБОТЧИКИ
    @FXML
    private void onSelectOnMapClick()
    {
        try
        {
            if (mapController == null)
            {
                Viewer.showErrorAlert("Ошибка", "Связь с главным контроллером утеряна.");
                return;
            }

            Stage stage = (Stage) nameField.getScene().getWindow();
            stage.hide(); 

            // Передаем контроллеру откуда мы открыли модалку, чтоб он готовился
            mapController.prepareForMapSelection(isOpenedFromList);
        }
        catch (Exception ex)
        {
            Viewer.showErrorAlert("Ошибка", ex.getMessage());
            ex.printStackTrace();
        }
    }

    @FXML
    private void onCreateTagClick()
    {
        String tagName = newTagField.getText().trim();
        if (tagName.isEmpty())
        {
            return;
        }

        try
        {
            int newId = database.createTag(tagName);
            if (newId != -1)
            {
                Tag created = new Tag(newId, null, tagName, false);
                addTagChipToUi(created, true); // Сразу делаем новый тег выбранным
                newTagField.clear();
            }
        }
        catch (SQLException e)
        {
            Viewer.showErrorAlert("Ошибка создания тега", "Возможно, тег с таким названием уже существует.");
        }
    }

    @FXML 
    private void onSaveClick()
    {
        try
        {
            // Получаем информацию из полей ввода
            String name = nameField.getText().trim();
            String address = addressField.getText().trim();
            String notes = notesArea.getText().trim();
            float lat = Float.parseFloat(latField.getText().trim());
            float lng = Float.parseFloat(lngField.getText().trim());
            String status = "OK";

            // Проверки на всякие проблемы
            if (name.isEmpty())
            {
                throw new IllegalArgumentException("Название не может быть пустым!");
            }

            if (!isValidServerAdress(address))
            {
                throw new IllegalArgumentException("Введен некорректный адрес");
            }

            if (lat < -90.0f || lat > 90.0f)
            {
                throw new IllegalArgumentException("Широта расположения должна находиться в диапазоне от -90 до 90!");
            }
            if (lng < -180.0f || lng > 180.0f)
            {
                throw new IllegalArgumentException("Долгота расположения должна находиться в диапазоне от -180 до 180!");
            }

            // Добавляем сервер в базу
            int generatedId = database.insertServer(name, lat, lng, ServerStatus.valueOf(status), address, notes);

            // Если все четко - создаем маркер
            if (generatedId != -1)
            {
                boolean showOnMap = false;
                boolean hasHardwareTag = false;

                // Привязываем все выбранные теги к новому серверу
                for (var entry : tagChips.entrySet())
                {
                    if (entry.getKey().isSelected())
                    {
                        Tag tag = entry.getValue();
                        database.addTagToServer(generatedId, tag.id());

                        if (SystemTag.SHOW_ON_MAP.key().equals(tag.key()))
                        {
                            showOnMap = true;
                        }
                        if (SystemTag.HARDWARE_ANALYTICS.key().equals(tag.key()))
                        {
                            hasHardwareTag = true;
                        }
                    }
                }

                mapController.addNewMarkerDirectly(generatedId, lat, lng, name, status, address, notes, showOnMap, showOnMap && hasHardwareTag);
            }

            // Закрываем окно
            Stage stage = (Stage) nameField.getScene().getWindow();
            stage.close();
        }
        catch (NumberFormatException ex)
        {
            Viewer.showErrorAlert("Ошибка ввода", "Координаты должны быть числами (разделитель — точка).");
        }
        catch (Exception ex)
        {
            Viewer.showErrorAlert("Ошибка", ex.getMessage());
        } 
    }

    // API, передающий выбранные на карте координаты
    public void populateCoordinates(double lat, double lng)
    {
        latField.setText(String.format(java.util.Locale.US, "%.5f", lat));
        lngField.setText(String.format(java.util.Locale.US, "%.5f", lng));

        Stage stage = (Stage) nameField.getScene().getWindow();
        stage.show();
    }

    // ВАЛИДАЦИЯ АДРЕСА
    private boolean isValidServerAdress(String address)
    {
        if (address == null || address.isEmpty())
        {
            return false;
        }

        String ipPattern = "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$";
        String domainPattern = "^([a-zA-Z0-9]([a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z]{2,6}$";

        if (address.matches(ipPattern) || address.matches(domainPattern))
        {
            return true;
        }

        try
        {
            java.net.URI uri = new java.net.URI(address);
            String host = uri.getHost();

            return host != null && (host.matches(ipPattern) || host.matches(domainPattern));
        }
        catch(java.net.URISyntaxException e)
        {
            return false;
        }
    }
}
