package uiux.lab;

import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.effect.BlendMode;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Главный контроллер приложения, управляющий двумя окнами:
 * - Окно 1: Сцена для создания и анимации фигур с поддержкой Drag&Drop
 * - Окно 2: Приёмник для фигур с возможностью изменения цвета и обратного перетаскивания
 */
public class MainController {

    private static final String UNIFORM_BG = "#e6e6e6";

    // Константы размеров игровых полей
    private static final double PLAYFIELD_PREF_W = 750;
    private static final double PLAYFIELD_PREF_H = 520;

    private static final double TARGET_PREF_W = 350;
    private static final double TARGET_PREF_H = 350;

    private static final double SHAPE_PADDING = 8.0;
    private static final double WINDOW_GAP = 10.0;

    // Компоненты сцен
    private final Pane playfield = new Pane();
    private final Pane targetField = new Pane();

    // Список движущихся фигур
    private final List<MovingShape> movingShapes = new ArrayList<>();
    private final Random random = new Random();

    // Режимы наложения фигур
    private final BlendMode[] blendModes = {
            BlendMode.SRC_OVER,
            BlendMode.MULTIPLY,
            BlendMode.DIFFERENCE,
            BlendMode.HARD_LIGHT,
    };

    private int blendModeIndex = 0;

    // Анимация и управление
    private AnimationTimer timer;
    private Label modeBadge;
    private Button startBtn;
    private Button stopBtn;

    public void start(Stage stage1, Stage stage2) {
        setupFirstWindow(stage1);
        setupSecondWindow(stage2);
        setupAnimation();
        setMotionButtonsState(false);
        placeStagesNicely(stage1, stage2);
    }

    private void setupFirstWindow(Stage stage) {
        playfield.setMinSize(PLAYFIELD_PREF_W, PLAYFIELD_PREF_H);
        playfield.setPrefSize(PLAYFIELD_PREF_W, PLAYFIELD_PREF_H);
        playfield.setMaxSize(PLAYFIELD_PREF_W, PLAYFIELD_PREF_H);
        playfield.setStyle(
                "-fx-background-color: " + UNIFORM_BG + ";" +
                        "-fx-background-radius: 12;" +
                        "-fx-border-color: #647487;" +
                        "-fx-border-radius: 12;" +
                        "-fx-border-width: 2;"
        );

        Button circleBtn = createShapeButton("Круг", ShapeType.CIRCLE, Color.CRIMSON);
        Button rectBtn = createShapeButton("Прямоугольник", ShapeType.RECTANGLE, Color.DODGERBLUE);
        Button ellipseBtn = createShapeButton("Эллипс", ShapeType.ELLIPSE, Color.LIMEGREEN);
        Button triangleBtn = createShapeButton("Треугольник", ShapeType.TRIANGLE, Color.GOLD);

        HBox figureButtons = new HBox(5, circleBtn, rectBtn, ellipseBtn, triangleBtn);

        startBtn = createActionButton("▶ Начать");
        stopBtn = createActionButton("■ Стоп");
        Button modeBtn = createActionButton("🔄 Режим");

        startBtn.setOnAction(e -> {
            startMotion();
            setMotionButtonsState(true);
        });

        stopBtn.setOnAction(e -> {
            stopMotion();
            setMotionButtonsState(false);
        });

        modeBtn.setOnAction(e -> {
            cycleBlendMode();
            updateModeBadge();
        });

        HBox actionButtons = new HBox(5, startBtn, stopBtn, modeBtn);

        modeBadge = new Label();
        updateModeBadge();
        modeBadge.setMinWidth(130);
        modeBadge.setPrefWidth(130);
        modeBadge.setStyle(
                "-fx-background-color: #2b71eb;" +
                        "-fx-text-fill: white;" +
                        "-fx-font-size: 11px;" +
                        "-fx-font-weight: 800;" +
                        "-fx-padding: 6 8 6 8;" +
                        "-fx-background-radius: 16;" +
                        "-fx-alignment: center;"
        );

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox topRow = new HBox(8, figureButtons, spacer, actionButtons, modeBadge);
        topRow.setPadding(new Insets(8));
        topRow.setStyle(
                "-fx-background-color: " + UNIFORM_BG + ";" +
                        "-fx-background-radius: 14;" +
                        "-fx-border-color: #bfccd9;" +
                        "-fx-border-radius: 14;" +
                        "-fx-border-width: 1.5;"
        );

        Label info = new Label("ПКМ - удалить | Drag&Drop между окнами");
        info.setStyle(
                "-fx-font-size: 11px;" +
                        "-fx-font-weight: 700;" +
                        "-fx-text-fill: #314152;" +
                        "-fx-padding: 2 2 2 4;"
        );

        StackPane playfieldWrapper = new StackPane(playfield);
        playfieldWrapper.setPadding(new Insets(2));
        VBox.setVgrow(playfieldWrapper, Priority.ALWAYS);

        VBox root = new VBox(6, topRow, info, playfieldWrapper);
        root.setPadding(new Insets(8));
        root.setStyle("-fx-background-color: " + UNIFORM_BG + ";");

        Scene scene = new Scene(root, 950, 680);
        scene.setFill(Color.web(UNIFORM_BG));

        stage.setTitle("Окно 1 — Сцена");
        stage.setResizable(false);
        stage.setScene(scene);
        stage.show();
    }

    private void setupSecondWindow(Stage stage) {
        targetField.setMinSize(TARGET_PREF_W, TARGET_PREF_H);
        targetField.setPrefSize(TARGET_PREF_W, TARGET_PREF_H);
        targetField.setMaxSize(TARGET_PREF_W, TARGET_PREF_H);
        targetField.setStyle(
                "-fx-background-color: " + UNIFORM_BG + ";" +
                        "-fx-background-radius: 20;" +
                        "-fx-border-color: #647487;" +
                        "-fx-border-radius: 12;" +
                        "-fx-border-width: 2;"
        );

        Label title = new Label("Окно 2 — Приёмник");
        title.setStyle(
                "-fx-font-size: 14px;" +
                        "-fx-font-weight: 800;" +
                        "-fx-text-fill: #314152;"
        );

        Label text = new Label("ЛКМ - удалить | ПКМ - цвет | Drag&Drop");
        text.setStyle(
                "-fx-font-size: 11px;" +
                        "-fx-font-weight: 700;" +
                        "-fx-text-fill: #314152;"
        );

        StackPane targetWrapper = new StackPane(targetField);
        targetWrapper.setPadding(new Insets(2));
        VBox.setVgrow(targetWrapper, Priority.ALWAYS);

        VBox root = new VBox(6, title, text, targetWrapper);
        root.setPadding(new Insets(8));
        root.setStyle("-fx-background-color: " + UNIFORM_BG + ";");

        Scene scene = new Scene(root, 400, 440);
        scene.setFill(Color.web(UNIFORM_BG));

        setupTargetDnD();
        setupPlayfieldDropFromTarget();

        stage.setTitle("Окно 2 — Приёмник");
        stage.setResizable(false);
        stage.setScene(scene);
        stage.show();
    }

    private void placeStagesNicely(Stage stage1, Stage stage2) {
        Rectangle2D vb = Screen.getPrimary().getVisualBounds();

        double stage1W = 950;
        double stage1H = 620;
        double stage2W = 400;
        double stage2H = 440;

        double totalWidth = stage1W + WINDOW_GAP + stage2W;
        double startX = vb.getMinX() + (vb.getWidth() - totalWidth) / 2;
        double startY = vb.getMinY() + (vb.getHeight() - stage1H) / 2;

        startX = Math.max(vb.getMinX() + 5, Math.min(startX, vb.getMaxX() - totalWidth - 5));
        startY = Math.max(vb.getMinY() + 5, Math.min(startY, vb.getMaxY() - stage1H - 5));

        stage1.setX(startX);
        stage1.setY(startY);

        stage2.setX(startX + stage1W + WINDOW_GAP);
        stage2.setY(startY);
    }

    private Button createShapeButton(String text, ShapeType type, Color color) {
        Button btn = new Button(text);
        btn.setPrefSize(90, 60);
        btn.setMinSize(90, 60);
        btn.setMaxSize(90, 60);
        btn.setGraphic(createIcon(type, color));
        btn.setContentDisplay(ContentDisplay.TOP);
        btn.setStyle(
                "-fx-background-color: linear-gradient(to bottom, #ffffff, #e8edf4);" +
                        "-fx-border-color: #b6c2d0;" +
                        "-fx-border-width: 1.5;" +
                        "-fx-border-radius: 10;" +
                        "-fx-background-radius: 10;" +
                        "-fx-font-size: 10px;" +
                        "-fx-font-weight: 700;" +
                        "-fx-text-fill: #24313d;" +
                        "-fx-padding: 4;"
        );

        btn.setOnAction(e -> addRandomShape(type, color));
        return btn;
    }

    private Button createActionButton(String text) {
        Button btn = new Button(text);
        btn.setPrefSize(100, 35);
        btn.setMinSize(100, 35);
        btn.setMaxSize(100, 35);
        btn.setStyle(inactiveActionButtonStyle());
        return btn;
    }

    private String inactiveActionButtonStyle() {
        return "-fx-background-color: linear-gradient(to bottom, #ffffff, #e8edf4);" +
                "-fx-border-color: #b3c0cf;" +
                "-fx-border-width: 1.5;" +
                "-fx-border-radius: 10;" +
                "-fx-background-radius: 10;" +
                "-fx-font-size: 11px;" +
                "-fx-font-weight: 800;" +
                "-fx-text-fill: #24313d;";
    }

    private String activeStartButtonStyle() {
        return "-fx-background-color: linear-gradient(to bottom, #d7f8de, #8fe59c);" +
                "-fx-border-color: #3da950;" +
                "-fx-border-width: 1.7;" +
                "-fx-border-radius: 10;" +
                "-fx-background-radius: 10;" +
                "-fx-font-size: 11px;" +
                "-fx-font-weight: 800;" +
                "-fx-text-fill: #124b1f;";
    }

    private String activeStopButtonStyle() {
        return "-fx-background-color: linear-gradient(to bottom, #ffe0e0, #ff9f9f);" +
                "-fx-border-color: #d04f4f;" +
                "-fx-border-width: 1.7;" +
                "-fx-border-radius: 10;" +
                "-fx-background-radius: 10;" +
                "-fx-font-size: 11px;" +
                "-fx-font-weight: 800;" +
                "-fx-text-fill: #6a1717;";
    }

    private void setMotionButtonsState(boolean moving) {
        if (startBtn == null || stopBtn == null) {
            return;
        }

        if (moving) {
            startBtn.setStyle(activeStartButtonStyle());
            stopBtn.setStyle(inactiveActionButtonStyle());
        } else {
            startBtn.setStyle(inactiveActionButtonStyle());
            stopBtn.setStyle(activeStopButtonStyle());
        }
    }

    private void updateModeBadge() {
        String modeName = blendModes[blendModeIndex].toString();
        modeBadge.setText(modeName);
    }

    private Shape createIcon(ShapeType type, Color color) {
        Shape icon;
        switch (type) {
            case CIRCLE:
                icon = new Circle(10);
                break;
            case RECTANGLE:
                icon = new Rectangle(20, 14);
                break;
            case ELLIPSE:
                icon = new Ellipse(12, 8);
                break;
            case TRIANGLE:
                icon = new Polygon(0.0, 18.0, 10.0, 0.0, 20.0, 18.0);
                break;
            default:
                throw new IllegalArgumentException("Unknown type");
        }

        icon.setFill(color);
        icon.setStroke(Color.BLACK);
        icon.setStrokeWidth(1.5);
        return icon;
    }

    private void addRandomShape(ShapeType type, Color color) {
        Shape shape = ShapeFactory.create(type, color);
        shape.setBlendMode(blendModes[blendModeIndex]);

        placeShapeRandomlyInside(shape, getPlayfieldWidth(), getPlayfieldHeight());
        attachContextDelete(shape, playfield, true);
        attachDragFromPlayfield(shape);

        playfield.getChildren().add(shape);
        movingShapes.add(new MovingShape(shape, randomVelocity()));
    }

    private void placeShapeRandomlyInside(Shape shape, double areaWidth, double areaHeight) {
        Bounds b = shape.getBoundsInLocal();

        double visibleWidth = b.getWidth();
        double visibleHeight = b.getHeight();

        double left = SHAPE_PADDING;
        double top = SHAPE_PADDING;
        double right = Math.max(left, areaWidth - visibleWidth - SHAPE_PADDING);
        double bottom = Math.max(top, areaHeight - visibleHeight - SHAPE_PADDING);

        double x = random(left, right);
        double y = random(top, bottom);
        boolean foundGoodSpot = false;
        int maxAttempts = 10;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (random.nextBoolean()) {
                x = left + (right - left) * Math.pow(random.nextDouble(), 1.5);
            } else {
                x = right - (right - left) * Math.pow(random.nextDouble(), 1.5);
            }

            if (random.nextBoolean()) {
                y = top + (bottom - top) * Math.pow(random.nextDouble(), 1.5);
            } else {
                y = bottom - (bottom - top) * Math.pow(random.nextDouble(), 1.5);
            }

            if (!isOverlappingTooMuch(shape, x, y)) {
                foundGoodSpot = true;
                break;
            }
        }

        if (!foundGoodSpot) {
            x = random(left, right);
            y = random(top, bottom);
        }

        relocateShapeByTopLeft(shape, x, y);
    }

    private boolean isOverlappingTooMuch(Shape newShape, double newX, double newY) {
        Bounds newBounds = newShape.getBoundsInLocal();
        double newArea = newBounds.getWidth() * newBounds.getHeight();

        for (Node node : playfield.getChildren()) {
            if (node instanceof Shape existingShape) {
                Bounds existingBounds = existingShape.getBoundsInParent();

                double overlapX = Math.max(0,
                        Math.min(newX + newBounds.getWidth(), existingBounds.getMaxX()) -
                                Math.max(newX, existingBounds.getMinX()));
                double overlapY = Math.max(0,
                        Math.min(newY + newBounds.getHeight(), existingBounds.getMaxY()) -
                                Math.max(newY, existingBounds.getMinY()));

                double overlapArea = overlapX * overlapY;
                double existingArea = existingBounds.getWidth() * existingBounds.getHeight();
                double minArea = Math.min(newArea, existingArea);

                if (minArea > 0 && overlapArea / minArea > 0.4) {
                    return true;
                }
            }
        }
        return false;
    }

    private void relocateShapeByTopLeft(Shape shape, double topLeftX, double topLeftY) {
        Bounds b = shape.getBoundsInLocal();
        shape.setLayoutX(topLeftX - b.getMinX());
        shape.setLayoutY(topLeftY - b.getMinY());
    }

    private void attachContextDelete(Shape shape, Pane parent, boolean removeFromMoving) {
        ContextMenu menu = new ContextMenu();

        MenuItem deleteItem = new MenuItem("Удалить");
        deleteItem.setOnAction(e -> {
            parent.getChildren().remove(shape);
            if (removeFromMoving) {
                movingShapes.removeIf(ms -> ms.getShape() == shape);
            }
        });

        MenuItem frontItem = new MenuItem("На передний план");
        frontItem.setOnAction(e -> shape.toFront());

        MenuItem backItem = new MenuItem("На задний план");
        backItem.setOnAction(e -> shape.toBack());

        menu.getItems().addAll(deleteItem, frontItem, backItem);

        shape.setOnContextMenuRequested(e ->
                menu.show(shape, e.getScreenX(), e.getScreenY()));
    }

    private void attachDragFromPlayfield(Shape shape) {
        shape.setOnDragDetected(e -> {
            Dragboard db = shape.startDragAndDrop(TransferMode.MOVE);

            ClipboardContent content = new ClipboardContent();
            content.putString(serialize(toDragData(shape)));
            db.setContent(content);

            e.consume();
        });
    }

    private void attachDragFromTarget(Shape shape) {
        shape.setOnDragDetected(e -> {
            Dragboard db = shape.startDragAndDrop(TransferMode.MOVE);

            ClipboardContent content = new ClipboardContent();
            content.putString(serialize(toDragData(shape)));
            db.setContent(content);

            e.consume();
        });
    }

    private DragData toDragData(Shape shape) {
        Color color = (Color) shape.getFill();

        if (shape instanceof Circle circle) {
            return new DragData(
                    ShapeType.CIRCLE.name(),
                    0, 0, circle.getRadius(),
                    DragData.colorToString(color)
            );
        }

        if (shape instanceof Rectangle rectangle) {
            return new DragData(
                    ShapeType.RECTANGLE.name(),
                    rectangle.getWidth(), rectangle.getHeight(), 0,
                    DragData.colorToString(color)
            );
        }

        if (shape instanceof Ellipse ellipse) {
            return new DragData(
                    ShapeType.ELLIPSE.name(),
                    ellipse.getRadiusX() * 2, ellipse.getRadiusY() * 2, 0,
                    DragData.colorToString(color)
            );
        }

        if (shape instanceof Polygon polygon) {
            Bounds b = polygon.getBoundsInLocal();
            return new DragData(
                    ShapeType.TRIANGLE.name(),
                    b.getWidth(), b.getHeight(), 0,
                    DragData.colorToString(color)
            );
        }

        throw new IllegalArgumentException("Unsupported shape");
    }

    private String serialize(DragData d) {
        return d.getType() + ";" + d.getWidth() + ";" + d.getHeight() + ";" + d.getRadius() + ";" + d.getColor();
    }

    private DragData deserialize(String s) {
        String[] parts = s.split(";");
        return new DragData(
                parts[0],
                Double.parseDouble(parts[1]),
                Double.parseDouble(parts[2]),
                Double.parseDouble(parts[3]),
                parts[4]
        );
    }

    private void setupTargetDnD() {
        targetField.setOnDragOver(e -> {
            if (e.getGestureSource() != targetField && e.getDragboard().hasString()) {
                e.acceptTransferModes(TransferMode.MOVE);
            }
            e.consume();
        });

        targetField.setOnDragDropped(e -> {
            Dragboard db = e.getDragboard();
            boolean success = false;

            if (db.hasString()) {
                DragData data = deserialize(db.getString());
                Shape newShape = ShapeFactory.createFromDragData(data);

                placeDroppedShapeInside(
                        newShape,
                        e.getX(),
                        e.getY(),
                        getTargetFieldWidth(),
                        getTargetFieldHeight()
                );

                setupTargetShapeBehavior(newShape);
                targetField.getChildren().add(newShape);

                removeDraggedFromPlayfield(data);
                success = true;
            }

            e.setDropCompleted(success);
            e.consume();
        });
    }

    private void setupPlayfieldDropFromTarget() {
        playfield.setOnDragOver(e -> {
            if (e.getGestureSource() != playfield && e.getDragboard().hasString()) {
                e.acceptTransferModes(TransferMode.MOVE);
            }
            e.consume();
        });

        playfield.setOnDragDropped(e -> {
            Dragboard db = e.getDragboard();
            boolean success = false;

            if (db.hasString()) {
                DragData data = deserialize(db.getString());
                Shape newShape = ShapeFactory.createFromDragData(data);
                newShape.setBlendMode(blendModes[blendModeIndex]);

                placeDroppedShapeInside(
                        newShape,
                        e.getX(),
                        e.getY(),
                        getPlayfieldWidth(),
                        getPlayfieldHeight()
                );

                attachContextDelete(newShape, playfield, true);
                attachDragFromPlayfield(newShape);

                playfield.getChildren().add(newShape);
                movingShapes.add(new MovingShape(newShape, randomVelocity()));

                removeDraggedFromTarget(data);
                success = true;
            }

            e.setDropCompleted(success);
            e.consume();
        });
    }

    private void placeDroppedShapeInside(Shape shape, double dropX, double dropY, double areaWidth, double areaHeight) {
        Bounds b = shape.getBoundsInLocal();

        double width = b.getWidth();
        double height = b.getHeight();

        double x = clamp(dropX - width / 2.0, SHAPE_PADDING, Math.max(SHAPE_PADDING, areaWidth - width - SHAPE_PADDING));
        double y = clamp(dropY - height / 2.0, SHAPE_PADDING, Math.max(SHAPE_PADDING, areaHeight - height - SHAPE_PADDING));

        relocateShapeByTopLeft(shape, x, y);
    }

    private void removeDraggedFromPlayfield(DragData data) {
        Shape found = null;

        for (MovingShape ms : movingShapes) {
            Shape s = ms.getShape();
            if (matches(s, data)) {
                found = s;
                break;
            }
        }

        if (found != null) {
            Shape finalFound = found;
            playfield.getChildren().remove(finalFound);
            movingShapes.removeIf(ms -> ms.getShape() == finalFound);
        }
    }

    private void removeDraggedFromTarget(DragData data) {
        Shape found = null;

        for (Node node : targetField.getChildren()) {
            if (node instanceof Shape shape && matches(shape, data)) {
                found = shape;
                break;
            }
        }

        if (found != null) {
            targetField.getChildren().remove(found);
        }
    }

    private boolean matches(Shape shape, DragData data) {
        Color shapeColor = (Color) shape.getFill();
        Color dataColor = DragData.colorFromString(data.getColor());

        if (!shapeColor.equals(dataColor)) {
            return false;
        }

        if (shape instanceof Circle circle && data.getType().equals(ShapeType.CIRCLE.name())) {
            return Math.abs(circle.getRadius() - data.getRadius()) < 0.001;
        }

        if (shape instanceof Rectangle rectangle && data.getType().equals(ShapeType.RECTANGLE.name())) {
            return Math.abs(rectangle.getWidth() - data.getWidth()) < 0.001 &&
                    Math.abs(rectangle.getHeight() - data.getHeight()) < 0.001;
        }

        if (shape instanceof Ellipse ellipse && data.getType().equals(ShapeType.ELLIPSE.name())) {
            return Math.abs(ellipse.getRadiusX() * 2 - data.getWidth()) < 0.001 &&
                    Math.abs(ellipse.getRadiusY() * 2 - data.getHeight()) < 0.001;
        }

        if (shape instanceof Polygon polygon && data.getType().equals(ShapeType.TRIANGLE.name())) {
            Bounds b = polygon.getBoundsInLocal();
            return Math.abs(b.getWidth() - data.getWidth()) < 0.001 &&
                    Math.abs(b.getHeight() - data.getHeight()) < 0.001;
        }

        return false;
    }

    private void setupTargetShapeBehavior(Shape shape) {
        attachDragFromTarget(shape);

        shape.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                targetField.getChildren().remove(shape);
            } else if (e.getButton() == MouseButton.SECONDARY) {
                Color current = (Color) shape.getFill();
                shape.setFill(ColorCycle.next(current));
            }
            e.consume();
        });
    }

    private void setupAnimation() {
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                double sceneWidth = getPlayfieldWidth();
                double sceneHeight = getPlayfieldHeight();

                for (MovingShape movingShape : movingShapes) {
                    movingShape.update(sceneWidth, sceneHeight);
                }
            }
        };
    }

    private void startMotion() {
        timer.start();
    }

    private void stopMotion() {
        timer.stop();
    }

    private void cycleBlendMode() {
        blendModeIndex = (blendModeIndex + 1) % blendModes.length;
        for (MovingShape ms : movingShapes) {
            ms.getShape().setBlendMode(blendModes[blendModeIndex]);
        }
    }

    private Point2D randomVelocity() {
        double speed = 0.8 + random.nextDouble() * 3.2;
        double angle = random.nextDouble() * 2 * Math.PI;

        double vx = speed * Math.cos(angle);
        double vy = speed * Math.sin(angle);

        return new Point2D(vx, vy);
    }

    private double getPlayfieldWidth() {
        double width = playfield.getWidth();
        return width > 0 ? width : playfield.getPrefWidth();
    }

    private double getPlayfieldHeight() {
        double height = playfield.getHeight();
        return height > 0 ? height : playfield.getPrefHeight();
    }

    private double getTargetFieldWidth() {
        double width = targetField.getWidth();
        return width > 0 ? width : targetField.getPrefWidth();
    }

    private double getTargetFieldHeight() {
        double height = targetField.getHeight();
        return height > 0 ? height : targetField.getPrefHeight();
    }

    private double random(double min, double max) {
        if (max <= min) {
            return min;
        }
        return min + random.nextDouble() * (max - min);
    }

    private double clamp(double value, double min, double max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}