package org.example.event_handling;

import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

public class Main extends Application {

    private Stage primaryStage;
    private BorderPane root;

    // Контейнер со строками "номер + поле ввода"
    private VBox fieldsBox;

    // Область протокола действий
    private TextArea logArea;

    // Окно с флажками
    private Stage checkStage;
    private VBox checkBoxContainer;

    // Списки строк, меток и полей
    private final List<HBox> fieldRows = new ArrayList<>();
    private final List<Label> numberLabels = new ArrayList<>();
    private final List<TextField> textFields = new ArrayList<>();

    // Список флажков второго окна
    private final List<CheckBox> checkBoxes = new ArrayList<>();

    // Состояние флажков нужно хранить отдельно,
    // чтобы оно не терялось после закрытия окна с флажками
    private final List<Boolean> checkBoxStates = new ArrayList<>();

    // Минимальный размер главного окна:
    // меньше этого размера окно уменьшать нельзя
    private static final double MIN_MAIN_WIDTH = 860;
    private static final double MIN_MAIN_HEIGHT = 500;

    // Единый размер кнопок главного окна
    private static final double MAIN_BUTTON_WIDTH = 170;
    private static final double MAIN_BUTTON_HEIGHT = 32;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        primaryStage.setTitle("Синхронизация полей ввода и флажков");

        root = new BorderPane();
        root.setPadding(new Insets(15));

        // Заголовок главного окна
        Label titleLabel = new Label("Синхронизация полей ввода и флажков");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;");
        BorderPane.setAlignment(titleLabel, Pos.CENTER);
        root.setTop(titleLabel);

        // Центральная часть: кнопки, поля, протокол
        createMainContent();

        Scene scene = new Scene(root, MIN_MAIN_WIDTH, MIN_MAIN_HEIGHT);
        primaryStage.setMinWidth(MIN_MAIN_WIDTH);
        primaryStage.setMinHeight(MIN_MAIN_HEIGHT);
        primaryStage.setScene(scene);
        primaryStage.show();

        log("Главное окно открыто");
    }

    // Главное окно:
    // 1) три кнопки
    // 2) шесть полей ввода с номерами
    // 3) протокол действий
    private void createMainContent() {
        VBox mainBox = new VBox(15);
        mainBox.setPadding(new Insets(10));
        mainBox.setFillWidth(true);

        // Группа из 3 кнопок
        HBox buttonsBox = new HBox(10);
        buttonsBox.setAlignment(Pos.CENTER_LEFT);

        Button scaleWindowButton = new Button("Масштаб");
        Button checkBoxWindowButton = new Button("Флажки");
        Button manageFieldsButton = new Button("Добавить / удалить");

        // Замечание 1:
        // делаем все кнопки одного размера
        configureMainButton(scaleWindowButton);
        configureMainButton(checkBoxWindowButton);
        configureMainButton(manageFieldsButton);

        // Обработчики кнопок главного окна
        scaleWindowButton.setOnAction(event -> openScaleWindow());
        checkBoxWindowButton.setOnAction(event -> openCheckBoxWindow());
        manageFieldsButton.setOnAction(event -> openManageFieldsWindow());

        buttonsBox.getChildren().addAll(
                scaleWindowButton,
                checkBoxWindowButton,
                manageFieldsButton
        );

        // Блок с полями ввода
        fieldsBox = new VBox(10);
        fieldsBox.setPadding(new Insets(10));
        fieldsBox.setFillWidth(true);
        fieldsBox.setStyle("-fx-border-color: gray; -fx-border-width: 1;");

        // По условию в начале 6 полей
        for (int i = 1; i <= 6; i++) {
            addFieldInternal(i - 1, String.valueOf(i), false);
        }

        ScrollPane fieldsScroll = new ScrollPane(fieldsBox);
        fieldsScroll.setFitToWidth(true);
        fieldsScroll.setPrefViewportHeight(220);
        fieldsScroll.setMaxWidth(Double.MAX_VALUE);

        // Протокол
        Label logLabel = new Label("Протокол действий:");
        logLabel.setStyle("-fx-font-weight: bold;");

        logArea = new TextArea();
        logArea.setEditable(false);
        logArea.setWrapText(true);
        logArea.setPrefHeight(170);
        logArea.setMaxWidth(Double.MAX_VALUE);

        // Замечание 2:
        // интерфейс должен красиво растягиваться при увеличении окна
        VBox.setVgrow(fieldsScroll, Priority.ALWAYS);
        VBox.setVgrow(logArea, Priority.ALWAYS);

        mainBox.getChildren().addAll(buttonsBox, fieldsScroll, logLabel, logArea);
        root.setCenter(mainBox);
    }

    private void configureMainButton(Button button) {
        button.setPrefWidth(MAIN_BUTTON_WIDTH);
        button.setMinWidth(MAIN_BUTTON_WIDTH);
        button.setMaxWidth(MAIN_BUTTON_WIDTH);
        button.setPrefHeight(MAIN_BUTTON_HEIGHT);
    }

    // Первое вспомогательное окно
    // Масштабирование главного окна
    private void openScaleWindow() {
        Stage scaleStage = new Stage();
        scaleStage.initOwner(primaryStage);
        scaleStage.initModality(Modality.NONE);
        scaleStage.setTitle("Масштабирование");

        VBox box = new VBox(12);
        box.setPadding(new Insets(15));
        box.setAlignment(Pos.CENTER_LEFT);

        Label label = new Label("Введите множитель:");
        TextField scaleField = new TextField();
        scaleField.setPromptText("Например: 1.2");

        Button applyButton = new Button("Применить");
        applyButton.setPrefWidth(120);

        // Масштабирование по Enter или по кнопке
        applyButton.setOnAction(event -> applyScale(scaleField.getText().trim()));
        scaleField.setOnAction(event -> applyButton.fire());

        box.getChildren().addAll(label, scaleField, applyButton);

        Scene scene = new Scene(box, 280, 140);
        scaleStage.setScene(scene);
        scaleStage.show();

        log("Открыто окно масштабирования");
    }

    // логичное масштабирование:
    // - не меньше минимального размера
    // - не больше видимой области экрана
    // - окно остаётся внутри экрана
    private void applyScale(String text) {
        if (text.isEmpty()) {
            showError("Поле множителя пустое.");
            log("Ошибка: пустой множитель");
            return;
        }

        try {
            double multiplier = Double.parseDouble(text);

            if (multiplier <= 0) {
                showError("Множитель должен быть больше 0.");
                log("Ошибка: множитель должен быть больше 0");
                return;
            }

            Rectangle2D screenBounds = Screen.getPrimary().getVisualBounds();

            double currentWidth = primaryStage.getWidth();
            double currentHeight = primaryStage.getHeight();

            double targetWidth = currentWidth * multiplier;
            double targetHeight = currentHeight * multiplier;

            // Ограничиваем снизу
            targetWidth = Math.max(targetWidth, MIN_MAIN_WIDTH);
            targetHeight = Math.max(targetHeight, MIN_MAIN_HEIGHT);

            // Ограничиваем сверху размерами экрана
            targetWidth = Math.min(targetWidth, screenBounds.getWidth());
            targetHeight = Math.min(targetHeight, screenBounds.getHeight());

            primaryStage.setWidth(targetWidth);
            primaryStage.setHeight(targetHeight);

            keepStageInsideScreen(screenBounds);

            log("Главное окно масштабировано. Новый размер: "
                    + (int) targetWidth + " x " + (int) targetHeight);
        } catch (NumberFormatException ex) {
            showError("Введите числовое значение.");
            log("Ошибка: введено нечисловое значение для масштаба");
        }
    }

    private void keepStageInsideScreen(Rectangle2D screenBounds) {
        double stageX = primaryStage.getX();
        double stageY = primaryStage.getY();
        double stageWidth = primaryStage.getWidth();
        double stageHeight = primaryStage.getHeight();

        if (stageX < screenBounds.getMinX()) {
            stageX = screenBounds.getMinX();
        }
        if (stageY < screenBounds.getMinY()) {
            stageY = screenBounds.getMinY();
        }
        if (stageX + stageWidth > screenBounds.getMaxX()) {
            stageX = screenBounds.getMaxX() - stageWidth;
        }
        if (stageY + stageHeight > screenBounds.getMaxY()) {
            stageY = screenBounds.getMaxY() - stageHeight;
        }

        primaryStage.setX(stageX);
        primaryStage.setY(stageY);
    }

    // Второе вспомогательное окно
    // Панель с флажками
    private void openCheckBoxWindow() {
        if (checkStage != null && checkStage.isShowing()) {
            checkStage.toFront();
            log("Окно флажков уже открыто");
            return;
        }

        checkStage = new Stage();
        checkStage.initOwner(primaryStage);
        checkStage.initModality(Modality.NONE);
        checkStage.setTitle("Флажки");

        checkBoxContainer = new VBox(10);
        checkBoxContainer.setPadding(new Insets(15));

        rebuildCheckBoxes();

        Scene scene = new Scene(checkBoxContainer, 320, 320);
        checkStage.setScene(scene);
        checkStage.show();

        log("Открыто окно флажков");
    }

    // Третье вспомогательное окно
    // Добавление и удаление полей
    private void openManageFieldsWindow() {
        Stage manageStage = new Stage();
        manageStage.initOwner(primaryStage);
        manageStage.initModality(Modality.NONE);
        manageStage.setTitle("Добавление и удаление");

        VBox rootBox = new VBox(16);
        rootBox.setPadding(new Insets(15));

        Label addLabel = new Label("Добавить новое поле на позицию:");
        Spinner<Integer> addSpinner =
                new Spinner<>(1, Math.max(1, textFields.size() + 1), textFields.size() + 1);
        addSpinner.setEditable(true);

        Button addButton = new Button("Добавить");
        addButton.setPrefWidth(120);

        VBox addBox = new VBox(8, addLabel, addSpinner, addButton);

        Label deleteLabel = new Label("Удалить поле с номером:");
        Spinner<Integer> deleteSpinner =
                new Spinner<>(1, Math.max(1, textFields.size()), Math.max(1, textFields.size()));
        deleteSpinner.setEditable(true);

        Button deleteButton = new Button("Удалить");
        deleteButton.setPrefWidth(120);

        VBox deleteBox = new VBox(8, deleteLabel, deleteSpinner, deleteButton);

        addButton.setOnAction(event -> {
            Integer number = readSpinnerValue(addSpinner);

            if (number == null) {
                showError("Некорректный номер поля для добавления.");
                log("Ошибка: неверный номер для добавления");
                return;
            }

            addFieldByNumber(number);

            addSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(
                            1,
                            Math.max(1, textFields.size() + 1),
                            textFields.size() + 1
                    )
            );

            deleteSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(
                            1,
                            Math.max(1, textFields.size()),
                            Math.max(1, textFields.size())
                    )
            );
        });

        deleteButton.setOnAction(event -> {
            Integer number = readSpinnerValue(deleteSpinner);

            if (number == null) {
                showError("Некорректный номер поля для удаления.");
                log("Ошибка: неверный номер для удаления");
                return;
            }

            removeFieldByNumber(number);

            addSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(
                            1,
                            Math.max(1, textFields.size() + 1),
                            textFields.size() + 1
                    )
            );

            deleteSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(
                            1,
                            Math.max(1, textFields.size()),
                            Math.max(1, textFields.size())
                    )
            );
        });

        Separator separator = new Separator();

        rootBox.getChildren().addAll(addBox, separator, deleteBox);

        Scene scene = new Scene(rootBox, 340, 240);
        manageStage.setScene(scene);
        manageStage.show();

        log("Открыто окно добавления/удаления полей");
    }

    // Создание строки:
    // метка с номером + текстовое поле
    private void addFieldInternal(int index, String initialValue, boolean writeToLog) {
        Label numberLabel = new Label();
        numberLabel.setPrefWidth(30);
        numberLabel.setMinWidth(30);

        TextField textField = new TextField(initialValue);
        textField.setPrefWidth(300);
        textField.setMaxWidth(Double.MAX_VALUE);

        HBox row = new HBox(10, numberLabel, textField);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(textField, Priority.ALWAYS);

        // подпись флажка изменяется не сразу при печати,
        // а только после нажатия Enter в текстовом поле
        textField.setOnAction(event -> {
            int currentIndex = textFields.indexOf(textField);
            if (currentIndex >= 0) {
                updateCheckBoxText(currentIndex);
                log("Подтверждён новый текст поля " + (currentIndex + 1)
                        + ": " + textField.getText());
            }
        });

        fieldRows.add(index, row);
        numberLabels.add(index, numberLabel);
        textFields.add(index, textField);

        // Для нового поля добавляем состояние флажка = false
        checkBoxStates.add(index, false);

        fieldsBox.getChildren().add(index, row);
        refreshNumbers();

        if (writeToLog) {
            log("Добавлено новое поле");
        }
    }

    // Добавление поля по номеру
    private void addFieldByNumber(int number) {
        if (number < 1 || number > textFields.size() + 1) {
            showError("Номер для добавления должен быть от 1 до " + (textFields.size() + 1));
            log("Ошибка: номер добавления вне диапазона");
            return;
        }

        addFieldInternal(number - 1, "", true);
        refreshStructure();

        log("Поле добавлено на позицию " + number);
    }

    // Удаление поля по номеру
    private void removeFieldByNumber(int number) {
        if (textFields.isEmpty()) {
            showError("Нет полей для удаления.");
            log("Ошибка: нет полей для удаления");
            return;
        }

        if (number < 1 || number > textFields.size()) {
            showError("Номер для удаления должен быть от 1 до " + textFields.size());
            log("Ошибка: номер удаления вне диапазона");
            return;
        }

        int index = number - 1;

        fieldsBox.getChildren().remove(fieldRows.get(index));
        fieldRows.remove(index);
        numberLabels.remove(index);
        textFields.remove(index);
        checkBoxStates.remove(index);

        refreshStructure();

        log("Удалено поле номер " + number);
    }

    // Обновление номеров меток
    private void refreshNumbers() {
        for (int i = 0; i < numberLabels.size(); i++) {
            numberLabels.get(i).setText((i + 1) + ".");
        }
    }

    private void refreshStructure() {
        refreshNumbers();

        for (int i = 0; i < textFields.size(); i++) {
            updateFieldBold(i, checkBoxStates.get(i));
        }

        rebuildCheckBoxesIfOpen();
    }

    // Построение окна флажков
    private void rebuildCheckBoxes() {
        if (checkBoxContainer == null) {
            return;
        }

        checkBoxContainer.getChildren().clear();
        checkBoxes.clear();

        for (int i = 0; i < textFields.size(); i++) {
            final int index = i;

            CheckBox checkBox = new CheckBox(buildCheckBoxTitle(index));

            // Замечание 4:
            // при повторном открытии окна состояние флажков
            // должно соответствовать реальному состоянию полей
            checkBox.setSelected(checkBoxStates.get(index));

            // Если состояние true, поле должно быть жирным
            updateFieldBold(index, checkBoxStates.get(index));

            checkBox.setOnAction(event -> {
                boolean selected = checkBox.isSelected();

                checkBoxStates.set(index, selected);
                updateFieldBold(index, selected);

                if (selected) {
                    log("Установлен флажок для поля " + (index + 1));
                } else {
                    log("Снят флажок для поля " + (index + 1));
                }
            });

            checkBoxes.add(checkBox);
            checkBoxContainer.getChildren().add(checkBox);
        }
    }

    private String buildCheckBoxTitle(int index) {
        return "Поле " + (index + 1) + ": " + textFields.get(index).getText();
    }

    // Если окно флажков уже открыто,
    // после добавления или удаления поля его нужно перестроить
    private void rebuildCheckBoxesIfOpen() {
        if (checkStage != null && checkStage.isShowing()) {
            rebuildCheckBoxes();
            log("Список флажков обновлён");
        }
    }

    // Изменение подписи флажка
    // после нажатия Enter в поле
    private void updateCheckBoxText(int index) {
        if (index >= 0 && index < checkBoxes.size()) {
            checkBoxes.get(index).setText(buildCheckBoxTitle(index));
        }
    }

    // Полужирный / обычный шрифт поля
    private void updateFieldBold(int index, boolean bold) {
        if (index < 0 || index >= textFields.size()) {
            return;
        }

        if (bold) {
            textFields.get(index).setStyle("-fx-font-weight: bold;");
        } else {
            textFields.get(index).setStyle("-fx-font-weight: normal;");
        }
    }

    // Проверка значения Spinner
    private Integer readSpinnerValue(Spinner<Integer> spinner) {
        try {
            spinner.increment(0);
            return spinner.getValue();
        } catch (Exception ex) {
            return null;
        }
    }

    // Сообщение об ошибке
    private void showError(String text) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Ошибка");
        alert.setHeaderText("Некорректное действие");
        alert.setContentText(text);
        alert.showAndWait();
    }

    // Протокол действий пользователя
    private void log(String text) {
        if (logArea != null) {
            logArea.appendText(text + "\n");
        }
        System.out.println(text);
    }
}