package uiux.lab.view;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import uiux.lab.theme.AppTheme;

public class UiFactory {

    private final AppTheme theme;

    public UiFactory(AppTheme theme) {
        this.theme = theme;
    }

    public Button navButton(String text) {
        Button button = new Button(text);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setStyle("""
                -fx-background-color: rgba(255,255,255,0.13);
                -fx-text-fill: white;
                -fx-font-size: 14px;
                -fx-font-weight: 800;
                -fx-background-radius: 13;
                -fx-padding: 11 13;
                -fx-cursor: hand;
                """);
        return button;
    }

    public Button primaryButton(String text) {
        Button button = new Button(text);
        button.setStyle("""
                -fx-background-color: linear-gradient(to right, #2563EB, #1D4ED8);
                -fx-text-fill: white;
                -fx-font-size: 13px;
                -fx-font-weight: 900;
                -fx-background-radius: 13;
                -fx-padding: 10 16;
                -fx-cursor: hand;
                """);
        return button;
    }

    public Button secondaryButton(String text) {
        Button button = new Button(text);
        button.setStyle(theme.isDark()
                ? """
                -fx-background-color: #1F2937;
                -fx-text-fill: #F9FAFB;
                -fx-font-size: 13px;
                -fx-font-weight: 800;
                -fx-background-radius: 13;
                -fx-border-color: #4B5563;
                -fx-border-radius: 13;
                -fx-padding: 9 14;
                -fx-cursor: hand;
                """
                : """
                -fx-background-color: white;
                -fx-text-fill: #1E293B;
                -fx-font-size: 13px;
                -fx-font-weight: 800;
                -fx-background-radius: 13;
                -fx-border-color: #CBD5E1;
                -fx-border-radius: 13;
                -fx-padding: 9 14;
                -fx-cursor: hand;
                """);
        return button;
    }

    public Button dangerButton(String text) {
        Button button = new Button(text);
        button.setStyle("""
                -fx-background-color: #FEE2E2;
                -fx-text-fill: #B91C1C;
                -fx-font-size: 13px;
                -fx-font-weight: 900;
                -fx-background-radius: 13;
                -fx-padding: 9 14;
                -fx-cursor: hand;
                """);
        return button;
    }

    public Label fieldLabel(String text) {
        Label label = new Label(text);
        label.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: " + theme.mutedText() + ";");
        return label;
    }

    public void styleInputs(Control... controls) {
        for (Control control : controls) {
            control.setStyle(theme.input());
        }
    }
}