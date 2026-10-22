package uiux.lab;

import javafx.scene.paint.Color;

import java.io.Serializable;

public class DragData implements Serializable {
    private final String type;
    private final double width;
    private final double height;
    private final double radius;
    private final String color;

    public DragData(String type, double width, double height, double radius, String color) {
        this.type = type;
        this.width = width;
        this.height = height;
        this.radius = radius;
        this.color = color;
    }

    public String getType() {
        return type;
    }

    public double getWidth() {
        return width;
    }

    public double getHeight() {
        return height;
    }

    public double getRadius() {
        return radius;
    }

    public String getColor() {
        return color;
    }

    public static String colorToString(Color color) {
        return color.toString();
    }

    public static Color colorFromString(String s) {
        return Color.web(s);
    }
}