package ru.miet.activitycontroller.ui;

import javafx.scene.shape.Circle;
import javafx.scene.control.ToggleButton;
import ru.miet.activitycontroller.core.ServerStatus;

public class UiUtilities
{
    /**
     * Применяет к кружку-индикатору набор CSS-классов, соответствующий статусу
     */
    public static void updateCircleColor(Circle circle, ServerStatus status)
    {
        if (circle == null) return;

        circle.getStyleClass().setAll("status-dot", switch (status)
        {
            case OK -> "status-ok";
            case WARNING -> "status-warning";
            case ERROR -> "status-error";
            case CONTROL -> "status-control";
            default -> "status-unknown";
        });
    }

    /**
     * Возвращает читаемое описание статуса для отображения в UI
     */
    public static String getStatusText(ServerStatus status)
    {
        if (status == null) return "Неизвестный статус";

        return switch (status)
        {
            case OK      -> "Все работает исправно";
            case ERROR   -> "Сервис работает некорректно. Выполните диагностику и обратитесь к системному администратору";
            case CONTROL -> "У сервиса замечены проблемы. Уже ведутся работы по их исправлению";
            case WARNING -> "Время ответа сервиса растет. Рекомендуется провести диагностику и следить за его дальнейшей работой";
        };
    }

    /**
     * Задаёт текст и CSS-классы для ToggleButton-переключателя контроля (ВКЛ/ВЫКЛ)
     */
    public static void applySwitchStyle(ToggleButton toggle, ServerStatus status)
    {
        if (toggle == null) return;

        if (status == ServerStatus.CONTROL)
        {
            toggle.setText("ВКЛ");
            toggle.getStyleClass().setAll("toggle-button", "switch-on");
        }
        else
        {
            toggle.setText("ВЫКЛ");
            toggle.getStyleClass().setAll("toggle-button", "switch-off");
        }
    }

    /**
     * Изменяет строку для корректного вызова скрипта в JavaScript
     * @return норм строка
     */
    public static String escapeJs(String s)
    {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("'",  "\\'")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029");
    }
}
