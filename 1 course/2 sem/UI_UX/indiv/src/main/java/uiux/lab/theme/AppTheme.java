package uiux.lab.theme;

public class AppTheme {

    private final boolean dark;

    public AppTheme(boolean dark) {
        this.dark = dark;
    }

    public boolean isDark() {
        return dark;
    }

    public String appBackground() {
        return dark
                ? "-fx-background-color: #0B1120; -fx-font-family: 'Segoe UI';"
                : "-fx-background-color: linear-gradient(to bottom right, #EEF4FF, #F8FAFC); -fx-font-family: 'Segoe UI';";
    }

    public String sidebar() {
        return dark
                ? "-fx-background-color: linear-gradient(to bottom, #020617, #111827);"
                : "-fx-background-color: linear-gradient(to bottom, #1E3A8A, #172554);";
    }

    public String card() {
        return dark
                ? """
                -fx-background-color: #111827;
                -fx-background-radius: 20;
                -fx-border-color: #374151;
                -fx-border-radius: 20;
                """
                : """
                -fx-background-color: rgba(255,255,255,0.97);
                -fx-background-radius: 20;
                -fx-border-color: #E2E8F0;
                -fx-border-radius: 20;
                -fx-effect: dropshadow(gaussian, rgba(15,23,42,0.07), 14, 0, 0, 6);
                """;
    }

    public String input() {
        return dark
                ? """
                -fx-background-color: #1F2937;
                -fx-control-inner-background: #1F2937;
                -fx-border-color: #4B5563;
                -fx-border-radius: 12;
                -fx-background-radius: 12;
                -fx-padding: 8;
                -fx-font-size: 13px;
                -fx-text-fill: #F9FAFB;
                -fx-prompt-text-fill: #9CA3AF;
                """
                : """
                -fx-background-color: #F8FAFC;
                -fx-control-inner-background: #F8FAFC;
                -fx-border-color: #CBD5E1;
                -fx-border-radius: 12;
                -fx-background-radius: 12;
                -fx-padding: 8;
                -fx-font-size: 13px;
                -fx-prompt-text-fill: #64748B;
                """;
    }

    public String table() {
        return dark
                ? """
                -fx-background-color: #111827;
                -fx-control-inner-background: #111827;
                -fx-table-cell-border-color: #374151;
                -fx-table-header-border-color: #374151;
                -fx-text-background-color: #F9FAFB;
                -fx-selection-bar: #1D4ED8;
                -fx-selection-bar-non-focused: #1E3A8A;
                """
                : """
                -fx-background-color: white;
                -fx-control-inner-background: white;
                -fx-table-cell-border-color: #E2E8F0;
                -fx-selection-bar: #DBEAFE;
                -fx-selection-bar-non-focused: #E0E7FF;
                """;
    }

    public String title(int size) {
        return "-fx-font-size: " + size + "px; -fx-font-weight: 900; -fx-text-fill: " + mainText() + ";";
    }

    public String muted() {
        return "-fx-font-size: 13px; -fx-text-fill: " + mutedText() + ";";
    }

    public String mainText() {
        return dark ? "#F9FAFB" : "#0F172A";
    }

    public String mutedText() {
        return dark ? "#D1D5DB" : "#64748B";
    }
}