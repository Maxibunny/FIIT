package uiux.lab;

import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;

import java.util.Random;

public class ShapeFactory {

    private static final Random RANDOM = new Random();

    public static Shape create(ShapeType type, Color color) {
        if (type == ShapeType.CIRCLE) {
            return createCircle(color);
        } else if (type == ShapeType.RECTANGLE) {
            return createRectangle(color);
        } else if (type == ShapeType.ELLIPSE) {
            return createEllipse(color);
        } else if (type == ShapeType.TRIANGLE) {
            return createTriangle(color);
        }

        throw new IllegalArgumentException("Unknown shape type");
    }

    public static Shape createFromDragData(DragData data) {
        Color color = DragData.colorFromString(data.getColor());
        ShapeType type = ShapeType.valueOf(data.getType());

        if (type == ShapeType.CIRCLE) {
            Circle circle = new Circle(data.getRadius());
            styleShape(circle, color);
            return circle;
        } else if (type == ShapeType.RECTANGLE) {
            Rectangle rectangle = new Rectangle(data.getWidth(), data.getHeight());
            styleShape(rectangle, color);
            return rectangle;
        } else if (type == ShapeType.ELLIPSE) {
            Ellipse ellipse = new Ellipse(data.getWidth() / 2.0, data.getHeight() / 2.0);
            styleShape(ellipse, color);
            return ellipse;
        } else if (type == ShapeType.TRIANGLE) {
            Polygon triangle = new Polygon(
                    0.0, data.getHeight(),
                    data.getWidth() / 2.0, 0.0,
                    data.getWidth(), data.getHeight()
            );
            styleShape(triangle, color);
            return triangle;
        }

        throw new IllegalArgumentException("Unknown drag shape type");
    }

    private static Circle createCircle(Color color) {
        double radius = random(20, 45);
        Circle circle = new Circle(radius);
        styleShape(circle, color);
        return circle;
    }

    private static Rectangle createRectangle(Color color) {
        double width = random(40, 90);
        double height = random(30, 70);
        Rectangle rectangle = new Rectangle(width, height);
        styleShape(rectangle, color);
        return rectangle;
    }

    private static Ellipse createEllipse(Color color) {
        double radiusX = random(25, 45);
        double radiusY = random(18, 35);
        Ellipse ellipse = new Ellipse(radiusX, radiusY);
        styleShape(ellipse, color);
        return ellipse;
    }

    private static Polygon createTriangle(Color color) {
        double width = random(40, 80);
        double height = random(40, 80);
        Polygon triangle = new Polygon(
                0.0, height,
                width / 2.0, 0.0,
                width, height
        );
        styleShape(triangle, color);
        return triangle;
    }

    private static void styleShape(Shape shape, Color color) {
        shape.setFill(color);
        shape.setStroke(Color.BLACK);
        shape.setStrokeWidth(2);
        shape.setSmooth(true);
    }

    private static double random(double min, double max) {
        return min + RANDOM.nextDouble() * (max - min);
    }
}