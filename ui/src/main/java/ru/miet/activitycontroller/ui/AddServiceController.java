package ru.miet.activitycontroller.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import ru.miet.activitycontroller.core.Database;
import ru.miet.activitycontroller.core.Database.ServerResult;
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
    @FXML private VBox coordinatesBox;
    @FXML private Button saveButton;
    
    // Остальные поля
    private boolean isOpenedFromList = false;
    private ServerResult editingServer = null;
    private Database database;
    private MapController mapController;
    private final Map<ToggleButton, Tag> tagChips = new HashMap<>();
    public static final float NO_COORDINATE = -999.0f;

    // ЗАВИСИМОСТИ
    public void setDependencies(Database database, MapController mapController)
    {
        this.database = database;
        this.mapController = mapController;
        tagsFlowPane.setHgap(LayoutScale.scaled(8.0));
        tagsFlowPane.setVgap(LayoutScale.scaled(8.0));
        loadAvailableTags();
    }

    public void setOpenedFromList(boolean openedFromList)
    {
        this.isOpenedFromList = openedFromList;
    }

    public void setEditingServer(ServerResult server)
    {
        this.editingServer = server;
        if (server == null) return;

        nameField.setText(server.name());
        addressField.setText(server.address());
        notesArea.setText(server.notes() != null ? server.notes() : "");
        saveButton.setText("Сохранить");

        boolean hasCoords = hasValidCoordinates(server.latitude(), server.longitude());
        if (hasCoords)
        {
            latField.setText(String.format(java.util.Locale.US, "%.5f", server.latitude()));
            lngField.setText(String.format(java.util.Locale.US, "%.5f", server.longitude()));
        }

        // Отмечаем чипы тех тегов, которые уже привязаны к этому серверу
        try
        {
            List<Tag> assigned = database.getTagsForServer(server.id());
            java.util.Set<Integer> assignedIds = new java.util.HashSet<>();
            for (Tag t : assigned) assignedIds.add(t.id());

            for (var entry : tagChips.entrySet())
            {
                boolean isAssigned = assignedIds.contains(entry.getValue().id());
                entry.getKey().setSelected(isAssigned);

                if (SystemTag.SHOW_ON_MAP.key().equals(entry.getValue().key()))
                {
                    updateCoordinatesVisibility(isAssigned);
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("Не удалось загрузить теги редактируемого сервера: " + e.getMessage());
        }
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

        // Если это тег показа на карте — привязываем к нему видимость полей координат
        if (SystemTag.SHOW_ON_MAP.key().equals(tag.key()))
        {
            updateCoordinatesVisibility(selected);
            chip.selectedProperty().addListener((obs, wasSelected, isSelected) -> {
                updateCoordinatesVisibility(isSelected);
            });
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
            String name = nameField.getText().trim();
            String address = addressField.getText().trim();
            String notes = notesArea.getText().trim();

            if (name.isEmpty())
            {
                throw new IllegalArgumentException("Название не может быть пустым!");
            }

            if (!isValidServerAdress(address))
            {
                throw new IllegalArgumentException("Введен некорректный адрес");
            }

            boolean showOnMap = false;
            boolean hasHardwareTag = false;
            for (var entry : tagChips.entrySet())
            {
                if (entry.getKey().isSelected())
                {
                    String key = entry.getValue().key();
                    if (SystemTag.SHOW_ON_MAP.key().equals(key)) showOnMap = true;
                    if (SystemTag.HARDWARE_ANALYTICS.key().equals(key)) hasHardwareTag = true;
                }
            }

            float lat = NO_COORDINATE;
            float lng = NO_COORDINATE;

            if (showOnMap)
            {
                lat = Float.parseFloat(latField.getText().trim());
                lng = Float.parseFloat(lngField.getText().trim());

                if (lat < -90.0f || lat > 90.0f)
                {
                    throw new IllegalArgumentException("Широта расположения должна находиться в диапазоне от -90 до 90!");
                }
                if (lng < -180.0f || lng > 180.0f)
                {
                    throw new IllegalArgumentException("Долгота расположения должна находиться в диапазоне от -180 до 180!");
                }
            }

            if (editingServer == null)
            {
                // РЕЖИМ ДОБАВЛЕНИЯ
                String status = "OK";
                int generatedId = database.insertServer(name, lat, lng, ServerStatus.valueOf(status), address, notes);

                if (generatedId != -1)
                {
                    for (var entry : tagChips.entrySet())
                    {
                        if (entry.getKey().isSelected())
                        {
                            database.addTagToServer(generatedId, entry.getValue().id());
                        }
                    }
                    mapController.addNewMarkerDirectly(generatedId, lat, lng, name, status, address, notes, showOnMap);
                }
            }
            else
            {
                // РЕЖИМ РЕДАКТИРОВАНИЯ
                int id = editingServer.id();
                database.setServerName(id, name);
                database.setServerAddress(id, address);
                database.setServerLocation(id, lat, lng);
                database.updateServerNotes(id, notes);

                // Синхронизируем теги (добавляем отмеченные, удаляем снятые)
                for (var entry : tagChips.entrySet())
                {
                    int tagId = entry.getValue().id();
                    if (entry.getKey().isSelected())
                    {
                        database.addTagToServer(id, tagId);
                    }
                    else
                    {
                        database.removeTagFromServer(id, tagId);
                    }
                }

                // Если сняли HARDWARE_ANALYTICS, а сервер был на контроле — сбрасываем статус в ERROR
                ServerStatus finalStatus = editingServer.status();
                if (!hasHardwareTag && finalStatus == ServerStatus.CONTROL)
                {
                    finalStatus = ServerStatus.ERROR;
                    database.updateServerStatus(id, finalStatus);
                }

                ServerResult updated = new ServerResult(id, name, lat, lng, finalStatus, address, notes);
                mapController.onServerUpdated(updated, showOnMap);
            }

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

    private void updateCoordinatesVisibility(boolean visible)
    {
        if (coordinatesBox != null)
        {
            coordinatesBox.setVisible(visible);
            coordinatesBox.setManaged(visible);
        }
    }

    // ВАЛИДАЦИЯ
    private boolean isValidServerAdress(String address)
    {
        if (address == null || address.isEmpty())
        {
            return false;
        }

        String ipPattern = "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$";
        String domainPattern = "^([a-zA-Z0-9]([a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z]{2,6}$";

        // Проверка TCP-адресов вида tcp://host:port
        if (address.startsWith("tcp://"))
        {
            String hostPort = address.substring("tcp://".length());
            int colon = hostPort.lastIndexOf(':');
            if (colon <= 0 || colon == hostPort.length() - 1)
            {
                return false;
            }
            String host = hostPort.substring(0, colon);
            try
            {
                int port = Integer.parseInt(hostPort.substring(colon + 1));
                boolean validPort = port >= 1 && port <= 65535;
                boolean validHost = host.equals("localhost") || host.matches(ipPattern) || host.matches(domainPattern);
                return validPort && validHost;
            }
            catch (NumberFormatException e)
            {
                return false;
            }
        }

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

    public static boolean hasValidCoordinates(float lat, float lng)
    {
        return lat >= -90.0f && lat <= 90.0f && lng >= -180.0f && lng <= 180.0f;
    }
}
