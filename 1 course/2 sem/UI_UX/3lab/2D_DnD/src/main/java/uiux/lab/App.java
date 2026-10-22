package uiux.lab;

import javafx.application.Application;
import javafx.stage.Stage;

public class App extends Application {

    @Override
    public void start(Stage primaryStage) {
        Stage secondStage = new Stage();
        MainController controller = new MainController();
        controller.start(primaryStage, secondStage);
    }

    public static void main(String[] args) {
        launch(args);
    }
}