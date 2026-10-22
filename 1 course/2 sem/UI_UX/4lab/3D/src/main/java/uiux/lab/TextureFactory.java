package uiux.lab;

import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;

import java.util.Random;

public class TextureFactory {

    private static final int SIZE = 256;

    public static Image createGrassTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(101);

        g.setFill(Color.web("#6dbf4b"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int i = 0; i < 1800; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            double h = 6 + random.nextDouble() * 10;
            g.setStroke(random.nextBoolean() ? Color.web("#2f7d32") : Color.web("#4b9b3e"));
            g.setLineWidth(1.1);
            g.strokeLine(x, y, x + random.nextDouble() * 3 - 1.5, y - h);
        }

        for (int i = 0; i < 120; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            g.setFill(Color.web("#8b6b3f"));
            g.fillOval(x, y, 3, 3);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#f3f0da"));
        return snapshot(canvas);
    }

    public static Image createSandTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(202);

        g.setFill(Color.web("#d9c27a"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int i = 0; i < 2400; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            double s = 1 + random.nextDouble() * 2.5;
            Color c = switch (random.nextInt(4)) {
                case 0 -> Color.web("#c9ae63");
                case 1 -> Color.web("#eddca2");
                case 2 -> Color.web("#b9964a");
                default -> Color.web("#dbc98a");
            };
            g.setFill(c);
            g.fillOval(x, y, s, s);
        }

        for (int i = 0; i < 25; i++) {
            double x = 20 + random.nextDouble() * 210;
            double y = 20 + random.nextDouble() * 210;
            g.setFill(Color.web("#9a7b3a"));
            g.fillOval(x, y, 6, 4);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#fff8db"));
        return snapshot(canvas);
    }

    public static Image createStoneTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(303);

        g.setFill(Color.web("#8b9097"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int i = 0; i < 130; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            double w = 20 + random.nextDouble() * 45;
            double h = 16 + random.nextDouble() * 38;

            g.setFill(random.nextBoolean() ? Color.web("#727882") : Color.web("#9ca3ab"));
            g.fillRoundRect(x, y, w, h, 10, 10);

            g.setStroke(Color.web("#636a73"));
            g.setLineWidth(1.2);
            g.strokeRoundRect(x, y, w, h, 10, 10);
        }

        for (int i = 0; i < 450; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            g.setFill(Color.rgb(255, 255, 255, 0.06));
            g.fillOval(x, y, 2.2, 2.2);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#e3e7ea"));
        return snapshot(canvas);
    }

    public static Image createWoodTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(404);

        g.setFill(Color.web("#8b5a2b"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int y = 0; y < SIZE; y += 32) {
            g.setFill((y / 32) % 2 == 0 ? Color.web("#7b4b24") : Color.web("#946334"));
            g.fillRect(0, y, SIZE, 32);

            g.setStroke(Color.rgb(50, 25, 10, 0.35));
            g.setLineWidth(2);
            g.strokeLine(0, y, SIZE, y);
        }

        for (int i = 0; i < 32; i++) {
            double centerY = 8 + random.nextDouble() * (SIZE - 16);
            g.setStroke(Color.rgb(65, 35, 12, 0.22));
            g.setLineWidth(1.2);

            for (int x = 0; x < SIZE; x += 6) {
                double wave = Math.sin((x / 18.0) + i) * (1.2 + random.nextDouble() * 1.5);
                g.strokeLine(x, centerY + wave, x + 6, centerY + wave + random.nextDouble() * 0.6);
            }
        }

        for (int i = 0; i < 8; i++) {
            double x = 25 + random.nextDouble() * 190;
            double y = 25 + random.nextDouble() * 190;
            g.setStroke(Color.rgb(55, 25, 10, 0.45));
            g.setLineWidth(2.2);
            g.strokeOval(x, y, 24, 14);
            g.strokeOval(x + 4, y + 2, 16, 10);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#f0d5b0"));
        return snapshot(canvas);
    }

    public static Image createLeafTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(505);

        g.setFill(Color.web("#2f5f2d"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int i = 0; i < 180; i++) {
            double x = random.nextDouble() * SIZE;
            double y = random.nextDouble() * SIZE;
            double w = 18 + random.nextDouble() * 26;
            double h = 10 + random.nextDouble() * 16;

            Color c = switch (random.nextInt(4)) {
                case 0 -> Color.web("#4a8b3d");
                case 1 -> Color.web("#6aaa4d");
                case 2 -> Color.web("#2e6a33");
                default -> Color.web("#84b85c");
            };

            g.setFill(c);
            g.fillOval(x, y, w, h);

            g.setStroke(Color.rgb(230, 255, 210, 0.25));
            g.setLineWidth(1);
            g.strokeLine(x + w / 2, y + 1, x + w / 2, y + h - 1);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#d6f0c0"));
        return snapshot(canvas);
    }

    public static Image createWaterTexture() {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();

        g.setFill(Color.web("#2c7fb8"));
        g.fillRect(0, 0, SIZE, SIZE);

        for (int y = 0; y < SIZE; y += 14) {
            g.setStroke(Color.rgb(255, 255, 255, 0.18));
            g.setLineWidth(2.0);

            for (int x = 0; x < SIZE; x += 8) {
                double yy1 = y + Math.sin((x + y) / 18.0) * 3.5;
                double yy2 = y + Math.sin((x + 8 + y) / 18.0) * 3.5;
                g.strokeLine(x, yy1, x + 8, yy2);
            }
        }

        for (int i = 0; i < 80; i++) {
            double x = 8 + i * 3 % SIZE;
            double y = 12 + (i * 19) % SIZE;
            g.setFill(Color.rgb(255, 255, 255, 0.10));
            g.fillOval(x, y, 16, 6);
        }

        drawFaceBorder(g, Color.web("#1e1e1e"), Color.web("#d8f2ff"));
        return snapshot(canvas);
    }

    public static Image createFloorTexture() {
        Canvas canvas = new Canvas(512, 512);
        GraphicsContext g = canvas.getGraphicsContext2D();
        Random random = new Random(606);

        g.setFill(Color.web("#6e4a2d"));
        g.fillRect(0, 0, 512, 512);

        for (int y = 0; y < 512; y += 64) {
            g.setFill((y / 64) % 2 == 0 ? Color.web("#7a5332") : Color.web("#644226"));
            g.fillRect(0, y, 512, 64);
            g.setStroke(Color.rgb(35, 20, 10, 0.45));
            g.setLineWidth(2.0);
            g.strokeLine(0, y, 512, y);
        }

        for (int i = 0; i < 70; i++) {
            double yy = random.nextDouble() * 512;
            g.setStroke(Color.rgb(40, 22, 10, 0.18));
            g.setLineWidth(1.2);
            for (int x = 0; x < 512; x += 7) {
                double w1 = Math.sin((x / 20.0) + i) * 2.4;
                double w2 = Math.sin(((x + 7) / 20.0) + i) * 2.4;
                g.strokeLine(x, yy + w1, x + 7, yy + w2);
            }
        }

        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return canvas.snapshot(params, null);
    }

    private static void drawFaceBorder(GraphicsContext g, Color outer, Color inner) {
        g.setStroke(outer);
        g.setLineWidth(12);
        g.strokeRect(0, 0, SIZE, SIZE);

        g.setStroke(inner);
        g.setLineWidth(4);
        g.strokeRect(8, 8, SIZE - 16, SIZE - 16);
    }

    private static Image snapshot(Canvas canvas) {
        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.TRANSPARENT);
        return canvas.snapshot(params, null);
    }
}