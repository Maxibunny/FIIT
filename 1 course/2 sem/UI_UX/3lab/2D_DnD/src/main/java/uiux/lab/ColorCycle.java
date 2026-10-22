package uiux.lab;

import javafx.scene.paint.Color;

import java.util.List;

public class ColorCycle {

    private static final List<Color> COLORS = List.of(
            Color.CRIMSON,
            Color.DODGERBLUE,
            Color.LIMEGREEN,
            Color.GOLD,
            Color.MEDIUMPURPLE,
            Color.ORANGE,
            Color.TURQUOISE
    );

    public static Color next(Color current) {
        int idx = COLORS.indexOf(current);
        if (idx == -1) {
            return COLORS.get(0);
        }
        return COLORS.get((idx + 1) % COLORS.size());
    }
}