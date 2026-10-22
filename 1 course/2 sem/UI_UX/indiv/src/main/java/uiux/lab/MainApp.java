package uiux.lab;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) {
        TeacherNotebookView view = new TeacherNotebookView();

        Scene scene = new Scene(view.getRoot(), 1100, 680);

        stage.setTitle("Записная книжка преподавателя");
        stage.setScene(scene);
        stage.setMinWidth(860);
        stage.setMinHeight(560);
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}