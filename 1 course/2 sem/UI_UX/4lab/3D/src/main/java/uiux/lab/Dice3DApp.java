package uiux.lab;

import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Box;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.Sphere;
import javafx.scene.transform.Rotate;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.util.List;
import java.util.Random;

public class Dice3DApp {

    private static final double CUBE_SIZE = 115;
    private static final double FLOOR_Y = 220;
    private static final double FLOOR_HEIGHT = 18;
    private static final double EDGE_THICKNESS = 5.5;

    // Учитываем, что ребра немного выступают за габарит куба
    private static final double CUBE_BOTTOM_EXTENT = CUBE_SIZE / 2.0 + EDGE_THICKNESS / 2.0;
    private static final double CUBE_REST_Y = FLOOR_Y - FLOOR_HEIGHT / 2.0 - CUBE_BOTTOM_EXTENT;

    private double anchorX;
    private double anchorY;
    private double anchorMouseRotateX = 0;
    private double anchorMouseRotateY = 0;

    // Вращение мышью по двум осям — можно смотреть куб со всех сторон
    private final Rotate mouseRotateX = new Rotate(0, Rotate.X_AXIS);
    private final Rotate mouseRotateY = new Rotate(0, Rotate.Y_AXIS);

    // Ориентация кубика в покое
    private final Rotate restRotateX = new Rotate(0, Rotate.X_AXIS);
    private final Rotate restRotateY = new Rotate(0, Rotate.Y_AXIS);
    private final Rotate restRotateZ = new Rotate(0, Rotate.Z_AXIS);

    // Дополнительное вращение во время полета
    private final Rotate spinX = new Rotate(0, Rotate.X_AXIS);
    private final Rotate spinY = new Rotate(0, Rotate.Y_AXIS);
    private final Rotate spinZ = new Rotate(0, Rotate.Z_AXIS);

    private final Random random = new Random();

    private Group diceGroup;
    private Group diceMouseGroup;
    private Group worldRoot;

    private PointLight pointLight;
    private AmbientLight ambientLight;
    private Sphere lightMarker;

    private Label infoLabel;
    private Slider ambientSlider;
    private Slider attenuationSlider;

    private boolean isThrowing = false;

    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: linear-gradient(to bottom, #0b1020, #12192a);");

        Group staticWorld = new Group();

        diceGroup = createDiceGroup();
        diceGroup.setTranslateX(0);
        diceGroup.setTranslateY(CUBE_REST_Y);
        diceGroup.setTranslateZ(0);

        diceMouseGroup = new Group(diceGroup);
        diceMouseGroup.getTransforms().addAll(mouseRotateX, mouseRotateY);

        Box floor = createFloor();
        Box backWall = createBackWall();
        Box leftWall = createLeftWall();
        Box rightWall = createRightWall();

        ambientLight = new AmbientLight(Color.color(0.22, 0.22, 0.22));

        pointLight = new PointLight(Color.color(0.95, 0.90, 0.82));
        pointLight.setTranslateX(-260);
        pointLight.setTranslateY(-250);
        pointLight.setTranslateZ(-300);

        lightMarker = new Sphere(12);
        PhongMaterial markerMaterial = new PhongMaterial();
        markerMaterial.setDiffuseColor(Color.web("#ffb000"));
        markerMaterial.setSpecularColor(Color.WHITE);
        markerMaterial.setSpecularPower(40);
        lightMarker.setMaterial(markerMaterial);
        lightMarker.setTranslateX(pointLight.getTranslateX());
        lightMarker.setTranslateY(pointLight.getTranslateY());
        lightMarker.setTranslateZ(pointLight.getTranslateZ());

        staticWorld.getChildren().addAll(
                backWall,
                leftWall,
                rightWall,
                floor,
                diceMouseGroup,
                ambientLight,
                pointLight,
                lightMarker
        );

        worldRoot = new Group(staticWorld);

        PerspectiveCamera camera = new PerspectiveCamera(true);
        camera.setTranslateZ(-1450);
        camera.setTranslateY(-60);
        camera.setNearClip(0.1);
        camera.setFarClip(7000);

        SubScene subScene = new SubScene(worldRoot, 1080, 760, true, SceneAntialiasing.BALANCED);
        subScene.setFill(Color.web("#0d1423"));
        subScene.setCamera(camera);

        root.setCenter(subScene);
        root.setRight(createControls());

        enableMouseRotation(subScene);
        updateLighting();

        Scene scene = new Scene(root, 1400, 800, true);
        stage.setTitle("Лабораторная 3D — Кубик");
        stage.setScene(scene);
        stage.show();

        subScene.widthProperty().bind(root.widthProperty().subtract(290));
        subScene.heightProperty().bind(root.heightProperty());
    }

    private Group createDiceGroup() {
        List<Image> textures = List.of(
                TextureFactory.createGrassTexture(),
                TextureFactory.createSandTexture(),
                TextureFactory.createStoneTexture(),
                TextureFactory.createWoodTexture(),
                TextureFactory.createLeafTexture(),
                TextureFactory.createWaterTexture()
        );

        MeshView diceMesh = DiceMeshFactory.createDice(CUBE_SIZE, textures);
        Group edges = createCubeEdges(CUBE_SIZE);

        Group group = new Group(diceMesh, edges);
        group.getTransforms().addAll(
                restRotateX, restRotateY, restRotateZ,
                spinX, spinY, spinZ
        );

        return group;
    }

    private Group createCubeEdges(double size) {
        Group group = new Group();

        double half = size / 2.0;
        double edge = 5.5;

        PhongMaterial edgeMaterial = new PhongMaterial();
        edgeMaterial.setDiffuseColor(Color.web("#241208"));
        edgeMaterial.setSpecularColor(Color.web("#ffd9aa"));
        edgeMaterial.setSpecularPower(18);

        // Ребра вдоль X
        group.getChildren().addAll(
                edgeBox(size + 2, edge, edge, 0, -half, -half, edgeMaterial),
                edgeBox(size + 2, edge, edge, 0, -half,  half, edgeMaterial),
                edgeBox(size + 2, edge, edge, 0,  half, -half, edgeMaterial),
                edgeBox(size + 2, edge, edge, 0,  half,  half, edgeMaterial)
        );

        // Ребра вдоль Y
        group.getChildren().addAll(
                edgeBox(edge, size + 2, edge, -half, 0, -half, edgeMaterial),
                edgeBox(edge, size + 2, edge,  half, 0, -half, edgeMaterial),
                edgeBox(edge, size + 2, edge, -half, 0,  half, edgeMaterial),
                edgeBox(edge, size + 2, edge,  half, 0,  half, edgeMaterial)
        );

        // Ребра вдоль Z
        group.getChildren().addAll(
                edgeBox(edge, edge, size + 2, -half, -half, 0, edgeMaterial),
                edgeBox(edge, edge, size + 2,  half, -half, 0, edgeMaterial),
                edgeBox(edge, edge, size + 2, -half,  half, 0, edgeMaterial),
                edgeBox(edge, edge, size + 2,  half,  half, 0, edgeMaterial)
        );

        return group;
    }

    private Box edgeBox(double w, double h, double d, double x, double y, double z, PhongMaterial material) {
        Box box = new Box(w, h, d);
        box.setTranslateX(x);
        box.setTranslateY(y);
        box.setTranslateZ(z);
        box.setMaterial(material);
        return box;
    }

    private Box createFloor() {
        Box floor = new Box(1200, FLOOR_HEIGHT, 1200);
        floor.setTranslateY(FLOOR_Y);

        PhongMaterial material = new PhongMaterial();
        material.setDiffuseMap(TextureFactory.createFloorTexture());
        material.setSpecularColor(Color.color(0.35, 0.30, 0.25));
        material.setSpecularPower(10);
        floor.setMaterial(material);

        return floor;
    }

    private Box createBackWall() {
        Box wall = new Box(1400, 680, 20);
        wall.setTranslateY(-35);
        wall.setTranslateZ(520);

        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.web("#4c5873"));
        material.setSpecularColor(Color.web("#a7b4d1"));
        material.setSpecularPower(8);
        wall.setMaterial(material);

        return wall;
    }

    private Box createLeftWall() {
        Box wall = new Box(20, 680, 1200);
        wall.setTranslateX(-600);
        wall.setTranslateY(-35);

        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.web("#253149"));
        wall.setMaterial(material);

        return wall;
    }

    private Box createRightWall() {
        Box wall = new Box(20, 680, 1200);
        wall.setTranslateX(600);
        wall.setTranslateY(-35);

        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.web("#253149"));
        wall.setMaterial(material);

        return wall;
    }

    private VBox createControls() {
        Label ambientLabel = new Label("Мощность фонового света");
        ambientSlider = new Slider(0.0, 1.0, 0.22);

        Label attenuationLabel = new Label("Сила затухания точечного света");
        attenuationSlider = new Slider(0.2, 2.8, 1.0);

        Button throwButton = new Button("Бросить кубик");

        infoLabel = new Label();
        infoLabel.setWrapText(true);

        ambientSlider.valueProperty().addListener((obs, oldV, newV) -> updateLighting());
        attenuationSlider.valueProperty().addListener((obs, oldV, newV) -> updateLighting());

        throwButton.setOnAction(e -> playThrowAnimation());

        VBox controls = new VBox(14,
                ambientLabel,
                ambientSlider,
                attenuationLabel,
                attenuationSlider,
                throwButton,
                infoLabel
        );

        controls.setPadding(new Insets(18));
        controls.setPrefWidth(290);
        controls.setAlignment(Pos.TOP_LEFT);

        controls.setStyle("""
                -fx-background-color: linear-gradient(to bottom, #eeeeee, #dbdbdb);
                -fx-border-color: #b8b8b8;
                -fx-border-width: 0 0 0 1;
                """);

        throwButton.setMaxWidth(Double.MAX_VALUE);
        throwButton.setStyle("""
                -fx-font-size: 15px;
                -fx-padding: 10 12 10 12;
                """);

        return controls;
    }

    private void updateLighting() {
        double ambientPower = ambientSlider.getValue();
        double attenuation = attenuationSlider.getValue();

        // ВАЖНО:
        // Для AmbientLight alpha-канал не дает нужной наглядности.
        // Поэтому сила фонового света задается через RGB.
        ambientLight.setColor(Color.color(ambientPower, ambientPower, ambientPower));

        // Чем больше затухание, тем дальше источник и тем слабее его цвет.
        double x = -220 - attenuation * 120;
        double y = -160 - attenuation * 65;
        double z = -170 - attenuation * 155;

        pointLight.setTranslateX(x);
        pointLight.setTranslateY(y);
        pointLight.setTranslateZ(z);

        lightMarker.setTranslateX(x);
        lightMarker.setTranslateY(y);
        lightMarker.setTranslateZ(z);

        double pointPower = Math.max(0.15, 1.15 - attenuation * 0.33);
        pointLight.setColor(Color.color(
                pointPower,
                pointPower * 0.93,
                pointPower * 0.84
        ));

        infoLabel.setText(String.format(
                "Фоновый свет: %.2f\nЗатухание: %.2f\n\n" +
                        "При малом затухании точечный источник ближе и ярче.\n" +
                        "При большом затухании он дальше и слабее.",
                ambientPower,
                attenuation
        ));
    }

    private void enableMouseRotation(SubScene subScene) {
        subScene.setOnMousePressed(event -> {
            if (isThrowing) {
                return;
            }

            anchorX = event.getSceneX();
            anchorY = event.getSceneY();
            anchorMouseRotateX = mouseRotateX.getAngle();
            anchorMouseRotateY = mouseRotateY.getAngle();
        });

        subScene.setOnMouseDragged(event -> {
            if (isThrowing) {
                return;
            }

            double newY = anchorMouseRotateY + (event.getSceneX() - anchorX) * 0.45;
            double newX = anchorMouseRotateX - (event.getSceneY() - anchorY) * 0.45;

            mouseRotateY.setAngle(newY);
            mouseRotateX.setAngle(newX);
        });
    }

    private void playThrowAnimation() {
        if (isThrowing) {
            return;
        }
        isThrowing = true;

        double startMouseX = mouseRotateX.getAngle();
        double startMouseY = mouseRotateY.getAngle();

        int landingFace = random.nextInt(6);

        double targetX = 0;
        double targetY = 0;
        double targetZ = 0;

        switch (landingFace) {
            case 0 -> {
                targetX = 0;
                targetY = 0;
                targetZ = 0;
            }
            case 1 -> {
                targetX = 0;
                targetY = 0;
                targetZ = 90;
            }
            case 2 -> {
                targetX = 0;
                targetY = 0;
                targetZ = -90;
            }
            case 3 -> {
                targetX = 180;
                targetY = 0;
                targetZ = 0;
            }
            case 4 -> {
                targetX = -90;
                targetY = 0;
                targetZ = 0;
            }
            case 5 -> {
                targetX = 90;
                targetY = 0;
                targetZ = 0;
            }
        }

        int extraSpinX = 360 * (2 + random.nextInt(3));
        int extraSpinY = 360 * (2 + random.nextInt(3));
        int extraSpinZ = 360 * (2 + random.nextInt(3));

        double currentRestX = restRotateX.getAngle();
        double currentRestY = restRotateY.getAngle();
        double currentRestZ = restRotateZ.getAngle();

        double targetRestX = normalizeToNearest(currentRestX, targetX);
        double targetRestY = normalizeToNearest(currentRestY, targetY);
        double targetRestZ = normalizeToNearest(currentRestZ, targetZ);

        double startX = diceGroup.getTranslateX();
        double startZ = diceGroup.getTranslateZ();

        double driftX = -90 + random.nextDouble() * 180;
        double driftZ = -70 + random.nextDouble() * 140;

        double midX = startX + driftX * 0.45;
        double midZ = startZ + driftZ * 0.45;

        double endX = driftX;
        double endZ = driftZ;

        // Перекатывание по направлению движения:
        // если куб едет по X, слегка наклоняем по Z;
        // если едет по Z, слегка наклоняем по X.
        double rollAroundX = 0;
        double rollAroundZ = 0;

        if (Math.abs(driftX) > Math.abs(driftZ)) {
            rollAroundZ = driftX > 0 ? -14 : 14;
        } else {
            rollAroundX = driftZ > 0 ? 14 : -14;
        }

        Timeline timeline = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(diceGroup.translateXProperty(), startX),
                        new KeyValue(diceGroup.translateYProperty(), CUBE_REST_Y),
                        new KeyValue(diceGroup.translateZProperty(), startZ),

                        new KeyValue(mouseRotateX.angleProperty(), startMouseX),
                        new KeyValue(mouseRotateY.angleProperty(), startMouseY),

                        new KeyValue(spinX.angleProperty(), spinX.getAngle()),
                        new KeyValue(spinY.angleProperty(), spinY.getAngle()),
                        new KeyValue(spinZ.angleProperty(), spinZ.getAngle()),

                        new KeyValue(restRotateX.angleProperty(), currentRestX),
                        new KeyValue(restRotateY.angleProperty(), currentRestY),
                        new KeyValue(restRotateZ.angleProperty(), currentRestZ)
                ),

                new KeyFrame(Duration.seconds(0.12),
                        new KeyValue(mouseRotateX.angleProperty(), 0, Interpolator.EASE_BOTH),
                        new KeyValue(mouseRotateY.angleProperty(), 0, Interpolator.EASE_BOTH)
                ),

                new KeyFrame(Duration.seconds(0.40),
                        new KeyValue(diceGroup.translateXProperty(), midX, Interpolator.EASE_OUT),
                        new KeyValue(diceGroup.translateYProperty(), CUBE_REST_Y - 210, Interpolator.EASE_OUT),
                        new KeyValue(diceGroup.translateZProperty(), midZ, Interpolator.EASE_OUT),

                        new KeyValue(spinX.angleProperty(), spinX.getAngle() + extraSpinX * 0.55, Interpolator.LINEAR),
                        new KeyValue(spinY.angleProperty(), spinY.getAngle() + extraSpinY * 0.55, Interpolator.LINEAR),
                        new KeyValue(spinZ.angleProperty(), spinZ.getAngle() + extraSpinZ * 0.55, Interpolator.LINEAR)
                ),

                // Касание поверхности
                new KeyFrame(Duration.seconds(0.92),
                        new KeyValue(diceGroup.translateXProperty(), endX, Interpolator.EASE_BOTH),
                        new KeyValue(diceGroup.translateYProperty(), CUBE_REST_Y + 5, Interpolator.EASE_IN),
                        new KeyValue(diceGroup.translateZProperty(), endZ, Interpolator.EASE_BOTH),

                        new KeyValue(spinX.angleProperty(), spinX.getAngle() + extraSpinX, Interpolator.LINEAR),
                        new KeyValue(spinY.angleProperty(), spinY.getAngle() + extraSpinY, Interpolator.LINEAR),
                        new KeyValue(spinZ.angleProperty(), spinZ.getAngle() + extraSpinZ, Interpolator.LINEAR),

                        new KeyValue(restRotateX.angleProperty(), targetRestX, Interpolator.EASE_BOTH),
                        new KeyValue(restRotateY.angleProperty(), targetRestY, Interpolator.EASE_BOTH),
                        new KeyValue(restRotateZ.angleProperty(), targetRestZ, Interpolator.EASE_BOTH)
                ),

                // Небольшой перекат по столу
                new KeyFrame(Duration.seconds(1.03),
                        new KeyValue(diceGroup.translateXProperty(), endX + driftX * 0.08, Interpolator.EASE_OUT),
                        new KeyValue(diceGroup.translateYProperty(), CUBE_REST_Y - 4, Interpolator.EASE_OUT),
                        new KeyValue(diceGroup.translateZProperty(), endZ + driftZ * 0.08, Interpolator.EASE_OUT),

                        new KeyValue(restRotateX.angleProperty(), targetRestX + rollAroundX, Interpolator.EASE_OUT),
                        new KeyValue(restRotateZ.angleProperty(), targetRestZ + rollAroundZ, Interpolator.EASE_OUT)
                ),

                // Мягкое успокоение
                new KeyFrame(Duration.seconds(1.18),
                        new KeyValue(diceGroup.translateXProperty(), endX, Interpolator.EASE_BOTH),
                        new KeyValue(diceGroup.translateYProperty(), CUBE_REST_Y, Interpolator.EASE_BOTH),
                        new KeyValue(diceGroup.translateZProperty(), endZ, Interpolator.EASE_BOTH),

                        new KeyValue(restRotateX.angleProperty(), targetRestX, Interpolator.EASE_BOTH),
                        new KeyValue(restRotateY.angleProperty(), targetRestY, Interpolator.EASE_BOTH),
                        new KeyValue(restRotateZ.angleProperty(), targetRestZ, Interpolator.EASE_BOTH)
                )
        );

        timeline.setOnFinished(e -> {
            diceGroup.setTranslateY(CUBE_REST_Y);
            restRotateX.setAngle(targetRestX);
            restRotateY.setAngle(targetRestY);
            restRotateZ.setAngle(targetRestZ);

            mouseRotateX.setAngle(0);
            mouseRotateY.setAngle(0);

            isThrowing = false;
        });

        timeline.play();
    }

    private double normalizeToNearest(double currentAngle, double targetBaseAngle) {
        double turns = Math.round((currentAngle - targetBaseAngle) / 360.0);
        return targetBaseAngle + turns * 360.0;
    }
}