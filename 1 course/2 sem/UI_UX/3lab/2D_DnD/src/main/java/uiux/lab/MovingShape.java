package uiux.lab;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.shape.Shape;

public class MovingShape {
    private final Shape shape;
    private Point2D velocity;

    public MovingShape(Shape shape, Point2D velocity) {
        this.shape = shape;
        this.velocity = velocity;
    }

    public Shape getShape() {
        return shape;
    }

    public Point2D getVelocity() {
        return velocity;
    }

    public void setVelocity(Point2D velocity) {
        this.velocity = velocity;
    }

    public void update(double sceneWidth, double sceneHeight) {
        shape.setLayoutX(shape.getLayoutX() + velocity.getX());
        shape.setLayoutY(shape.getLayoutY() + velocity.getY());

        Bounds b = shape.getBoundsInParent();

        if (b.getMinX() <= 0 || b.getMaxX() >= sceneWidth) {
            velocity = new Point2D(-velocity.getX(), velocity.getY());
        }

        if (b.getMinY() <= 0 || b.getMaxY() >= sceneHeight) {
            velocity = new Point2D(velocity.getX(), -velocity.getY());
        }

        // Коррекция после отскока
        b = shape.getBoundsInParent();

        if (b.getMinX() < 0) {
            shape.setLayoutX(shape.getLayoutX() - b.getMinX());
        }
        if (b.getMaxX() > sceneWidth) {
            shape.setLayoutX(shape.getLayoutX() - (b.getMaxX() - sceneWidth));
        }
        if (b.getMinY() < 0) {
            shape.setLayoutY(shape.getLayoutY() - b.getMinY());
        }
        if (b.getMaxY() > sceneHeight) {
            shape.setLayoutY(shape.getLayoutY() - (b.getMaxY() - sceneHeight));
        }
    }
}