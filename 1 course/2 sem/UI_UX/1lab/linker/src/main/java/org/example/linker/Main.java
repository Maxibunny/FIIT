package org.example.linker;

import javafx.application.Application; // базовый класс JavaFX-приложения
import javafx.geometry.Insets;         // отступы
import javafx.geometry.Pos;            // выравнивание
import javafx.scene.Scene;             // сцена
import javafx.scene.control.Button;    // кнопка
import javafx.scene.control.Label;     // текстовая надпись
import javafx.scene.layout.AnchorPane; // компоновщик с привязками
import javafx.scene.layout.BorderPane; // главный компоновщик по сторонам
import javafx.scene.layout.FlowPane;   // компоновщик "потоком"
import javafx.scene.layout.GridPane;   // сетка
import javafx.scene.layout.HBox;       // горизонтальный компоновщик
import javafx.scene.layout.StackPane;  // наложение элементов
import javafx.scene.layout.TilePane;   // плиточный компоновщик
import javafx.scene.layout.VBox;       // вертикальный компоновщик
import javafx.stage.Stage;             // окно приложения

import java.util.ArrayList;            // динамический список
import java.util.List;                 // интерфейс списка

public class Main extends Application {

    // надписи
    private Label selectedSeatLabel; // с выбранными местами
    private Label countLabel;        // с количеством мест
    private Label totalPriceLabel;   // с общей суммой
    private Label statusLabel;       // со статусом действий

    private final List<Button> selectedSeats = new ArrayList<>(); // список выбранных мест
    private final int seatPrice = 450; // цена одного места

    public static void main(String[] args) {
        launch(args); // запуск JavaFX-приложения
    }

    @Override
    public void start(Stage stage) {
        stage.setTitle("Cinema"); // заголовок окна

        // 1 Компоновщик
        // BorderPane - основной контейнер всего окна
        BorderPane root = new BorderPane();              // основной контейнер
        root.setPadding(new Insets(15)); // внешний отступ

        // Верхняя часть окна
        Label titleLabel = new Label("Фильм: Солнце");                 // название фильма
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold;"); // стиль заголовка
        BorderPane.setAlignment(titleLabel, Pos.CENTER);                    // выравнивание по центру
        root.setTop(titleLabel);                                            // помещаем заголовок вверх

        // 2 Компоновщик
        // VBox - вертикальное расположение блоков — левая панель с информацией
        VBox infoBox = new VBox(10);                 // вертикальный блок с расстоянием 10
        infoBox.setPadding(new Insets(10)); // внутренний отступ
        infoBox.setPrefWidth(220);                          // желаемая ширина блока

        Label hallLabel = new Label("Зал: 3");
        Label timeLabel = new Label("Время: 18:30");
        Label priceLabel = new Label("Цена за место: 450 руб.");
        selectedSeatLabel = new Label("Выбранные места: нет");
        countLabel = new Label("Количество мест: 0");
        totalPriceLabel = new Label("Сумма: 0 руб.");
        statusLabel = new Label("Статус: выбор мест");

        // добавляем все надписи в левый блок
        infoBox.getChildren().addAll(
                hallLabel,
                timeLabel,
                priceLabel,
                selectedSeatLabel,
                countLabel,
                totalPriceLabel,
                statusLabel
        );
        root.setLeft(infoBox); // помещаем блок влево

        // Центральная часть окна: экран + места
        VBox centerBox = new VBox(15);                // вертикальный контейнер по центру
        centerBox.setAlignment(Pos.TOP_CENTER);               // выравнивание сверху по центру
        centerBox.setPadding(new Insets(10)); // внутренний отступ

        // 3 Компоновщик
        // StackPane — блок экрана
        StackPane screenPane = new StackPane();                                           // контейнер для "экрана"
        screenPane.setPrefSize(380, 45);                               // размер блока
        screenPane.setStyle("-fx-background-color: lightblue; -fx-border-color: black;"); // стиль блока
        Label screenLabel = new Label("ЭКРАН");                                      // надпись экран
        screenLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");              // стиль надписи
        screenPane.getChildren().add(screenLabel);                                        // добавляем надпись в блок

        // 4 Компоновщик
        // GridPane — сетка мест
        GridPane seatsGrid = new GridPane();                  // сетка для мест
        seatsGrid.setHgap(8);                                 // расстояние по горизонтали
        seatsGrid.setVgap(8);                                 // расстояние по вертикали
        seatsGrid.setAlignment(Pos.CENTER);                   // выравнивание сетки
        seatsGrid.setPadding(new Insets(10)); // внутренний отступ

        int rows = 5; // число рядов
        int cols = 6; // число мест в ряду

        for (int row = 0; row < rows; row++) {                                      // цикл по рядам
            for (int col = 0; col < cols; col++) {                                  // цикл по местам в ряду
                Button seatButton = new Button((row + 1) + "-" + (col + 1));   // кнопка-место
                seatButton.setPrefSize(55, 40);                  // размер кнопки
                seatButton.setStyle("-fx-background-color: lightgreen;");           // свободное место — зелёное

                seatButton.setOnAction(event -> selectSeat(seatButton)); // обработка нажатия
                seatsGrid.add(seatButton, col, row);                                // добавляем кнопку в сетку
            }
        }

        centerBox.getChildren().addAll(screenPane, seatsGrid); // добавляем экран и места
        root.setCenter(centerBox);                             // помещаем в центр окна

        // 5 Компоновщик
        // AnchorPane — правая памятка
        AnchorPane rightPane = new AnchorPane(); // контейнер с привязкой элементов
        rightPane.setPrefWidth(180);             // ширина правого блока

        Label helpTitle = new Label("Памятка");
        helpTitle.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;"); // стиль заголовка

        Label helpText = new Label(
                "1. Нажми на место\n" +
                        "2. Можно выбрать несколько мест\n" +
                        "3. Повторное нажатие снимает выбор\n" +
                        "4. Нажми Купить"
        );

        AnchorPane.setTopAnchor(helpTitle, 10.0);  // отступ сверху
        AnchorPane.setLeftAnchor(helpTitle, 10.0); // отступ слева

        AnchorPane.setTopAnchor(helpText, 40.0);  // отступ сверху
        AnchorPane.setLeftAnchor(helpText, 10.0); // отступ слева

        rightPane.getChildren().addAll(helpTitle, helpText); // добавляем памятку
        root.setRight(rightPane);                            // помещаем памятку вправо

        // Нижняя часть окна
        VBox bottomArea = new VBox(10); // вертикальный блок снизу

        // 6 Компоновщик
        // FlowPane — легенда цветов
        FlowPane legendPane = new FlowPane();                  // контейнер для легенды
        legendPane.setHgap(10);                                // горизонтальный отступ
        legendPane.setVgap(10);                                // вертикальный отступ
        legendPane.setPadding(new Insets(10)); // внутренний отступ
        legendPane.setAlignment(Pos.CENTER_LEFT);              // выравнивание влево

        Label freeSeat = new Label("Свободно");
        freeSeat.setStyle("-fx-background-color: lightgreen; -fx-padding: 5 10 5 10;"); // зелёный цвет

        Label chosenSeat = new Label("Выбрано");
        chosenSeat.setStyle("-fx-background-color: gold; -fx-padding: 5 10 5 10;"); // жёлтый цвет

        Label boughtSeat = new Label("Куплено");
        boughtSeat.setStyle("-fx-background-color: lightgray; -fx-padding: 5 10 5 10;"); // серый цвет

        legendPane.getChildren().addAll(freeSeat, chosenSeat, boughtSeat); // добавляем легенду

        // 7 Компоновщик
        // TilePane — блок быстрых действий
        TilePane quickActionsPane = new TilePane();                 // контейнер быстрых кнопок
        quickActionsPane.setHgap(10);                               // горизонтальный отступ
        quickActionsPane.setVgap(10);                               // вертикальный отступ
        quickActionsPane.setPrefColumns(3);                         // число колонок
        quickActionsPane.setPadding(new Insets(5)); // внутренний отступ

        // Кнопки
        Button removeLastButton = new Button("Снять последнее место");
        Button clearInfoButton = new Button("Очистить статус");

        // Ширина кнопок
        removeLastButton.setPrefWidth(160);
        clearInfoButton.setPrefWidth(160);

        removeLastButton.setOnAction(event -> removeLastSeat());                                           // снимаем последнее место
        clearInfoButton.setOnAction(event -> statusLabel.setText("Статус: выбор мест"));                   // сбрасываем статус

        quickActionsPane.getChildren().addAll(removeLastButton, clearInfoButton); // добавляем кнопки

        // 8 Компоновщик
        // HBox — основные кнопки снизу
        HBox bottomBox = new HBox(10);                // горизонтальный контейнер кнопок
        bottomBox.setPadding(new Insets(10)); // внутренний отступ
        bottomBox.setAlignment(Pos.CENTER);                   // выравнивание по центру

        // Кнопки
        Button buyButton = new Button("Купить");
        Button clearButton = new Button("Очистить");
        Button closeButton = new Button("Закрыть окно заказа");

        buyButton.setOnAction(event -> buySeat());          // обработка покупки
        clearButton.setOnAction(event -> clearSelection()); // очистка выбора
        closeButton.setOnAction(event -> stage.close());    // закрытие окна

        bottomBox.getChildren().addAll(buyButton, clearButton, closeButton); // добавляем кнопки в блок

        bottomArea.getChildren().addAll(legendPane, quickActionsPane, bottomBox); // собираем нижнюю часть
        root.setBottom(bottomArea); // помещаем вниз

        Scene scene = new Scene(root, 980, 470); // создаём сцену
        stage.setScene(scene);                                // ставим сцену в окно
        stage.show();                                         // показываем окно
    }

    private void selectSeat(Button seatButton) { // выбор или снятие выбора места
        if (seatButton.isDisable()) {            // если место уже куплено
            return;                              // ничего не делаем
        }

        if (selectedSeats.contains(seatButton)) {                                             // если место уже выбрано
            selectedSeats.remove(seatButton);                                                 // убираем из списка выбранных
            seatButton.setStyle("-fx-background-color: lightgreen;");                         // делаем зелёным
            statusLabel.setText("Статус: место " + seatButton.getText() + " снова свободно"); // меняем статус
        } else {                                                                              // если место ещё не выбрано
            selectedSeats.add(seatButton);                                                    // добавляем в список выбранных
            seatButton.setStyle("-fx-background-color: gold;");                               // делаем жёлтым
            statusLabel.setText("Статус: выбрано место " + seatButton.getText());             // меняем статус
        }

        updateInfo();                                                                         // обновляем информацию слева
    }

    private void clearSelection() { // очистка всех выбранных мест
        for (Button seat : selectedSeats) {                     // проходим по выбранным местам
            seat.setStyle("-fx-background-color: lightgreen;"); // возвращаем зелёный цвет
        }

        selectedSeats.clear();                                  // очищаем список выбранных мест
        statusLabel.setText("Статус: выбор очищен");            // меняем статус
        updateInfo();                                           // обновляем информацию
    }

    private void buySeat() { // покупка выбранных мест
        if (selectedSeats.isEmpty()) {                                // если ничего не выбрано
            selectedSeatLabel.setText("Сначала выберите места");      // сообщение пользователю
            statusLabel.setText("Статус: покупка невозможна");        // меняем статус
            return;
        }

        List<Button> seatsToBuy = new ArrayList<>(selectedSeats);     // копия списка выбранных мест
        int boughtCount = seatsToBuy.size();                          // сколько мест покупаем

        for (Button seat : seatsToBuy) {                              // проходим по выбранным местам
            seat.setStyle("-fx-background-color: lightgray;");        // красим в серый
            seat.setDisable(true);                                    // делаем недоступными
        }

        selectedSeats.clear();                                        // очищаем список выбранных
        selectedSeatLabel.setText("Покупка завершена");               // сообщение о завершении
        statusLabel.setText("Статус: куплено мест — " + boughtCount); // показываем количество купленных
        updateInfo();
    }

    private void removeLastSeat() { // снять последнее выбранное место
        if (selectedSeats.isEmpty()) {                                           // если список пустой
            statusLabel.setText("Статус: нет выбранных мест");                   // сообщение пользователю
            return;
        }

        Button lastSeat = selectedSeats.remove(selectedSeats.size() - 1);  // берём последнее место
        lastSeat.setStyle("-fx-background-color: lightgreen;");                  // возвращаем зелёный цвет
        statusLabel.setText("Статус: снят выбор с места " + lastSeat.getText()); // обновляем статус
        updateInfo();
    }

    private void updateInfo() { // обновление левой панели с информацией
        if (selectedSeats.isEmpty()) {                         // если мест нет
            selectedSeatLabel.setText("Выбранные места: нет"); // нет выбранных мест
            countLabel.setText("Количество мест: 0");          // количество 0
            totalPriceLabel.setText("Сумма: 0 руб.");          // сумма 0
            return;
        }

        StringBuilder seatsText = new StringBuilder();        // строка со списком мест
        for (int i = 0; i < selectedSeats.size(); i++) {      // цикл по выбранным местам
            seatsText.append(selectedSeats.get(i).getText()); // добавляем название места
            if (i < selectedSeats.size() - 1) {               // если это не последнее место
                seatsText.append(", ");                       // добавляем запятую
            }
        }

        selectedSeatLabel.setText("Выбранные места: " + seatsText);                        // выводим список мест
        countLabel.setText("Количество мест: " + selectedSeats.size());                    // выводим количество
        totalPriceLabel.setText("Сумма: " + (selectedSeats.size() * seatPrice) + " руб."); // считаем сумму
    }
}