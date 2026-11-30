package ru.miet.activitycontroller.ui;

import java.awt.*;

public class LayoutScale
{
    // Множитель размера экрана
    private static final double SCREEN_SCALE;

    // Считаем множитель по ширине экрана
    static
    {
        double scale = 1.0;
        try
        {
            double screenWidth = Toolkit.getDefaultToolkit().getScreenSize().getWidth();
            scale = screenWidth / 1920.0;
        }
        catch(Exception e)
        {
            System.out.println("Ошибка получения размеров");
        }

        SCREEN_SCALE = scale;
    }

    // Геттер множителя
    public static double getScreenScale()
    {
        return SCREEN_SCALE;
    }

    /**
     * Рассчитывает нормальный размер обьекта на экране для разных разрешений
     */
    public static double scaled(double baseValue)
    {
        return baseValue * SCREEN_SCALE;
    }
}
