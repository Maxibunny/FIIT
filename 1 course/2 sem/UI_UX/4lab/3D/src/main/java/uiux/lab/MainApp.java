package uiux.lab;

import javafx.application.Application;
import javafx.stage.Stage;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) {
        new Dice3DApp().start(stage);
    }

    public static void main(String[] args) {
        launch(args);
    }
}