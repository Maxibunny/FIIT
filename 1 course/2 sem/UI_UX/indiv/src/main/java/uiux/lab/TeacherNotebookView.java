package uiux.lab;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import uiux.lab.model.RecordType;
import uiux.lab.model.TeacherRecord;
import uiux.lab.storage.RecordStorage;
import uiux.lab.theme.AppTheme;
import uiux.lab.util.TimeUtil;
import uiux.lab.view.UiFactory;

import java.io.File;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;

public class TeacherNotebookView {

    private final RecordStorage storage = new RecordStorage();
    private final ObservableList<TeacherRecord> records = storage.load();
    private final FilteredList<TeacherRecord> filteredRecords = new FilteredList<>(records);

    private final BorderPane root = new BorderPane();
    private final StackPane content = new StackPane();
    private final TableView<TeacherRecord> table = new TableView<>();

    private final ComboBox<String> typeBox = new ComboBox<>();
    private final ComboBox<String> dayBox = new ComboBox<>();
    private final DatePicker datePicker = new DatePicker(LocalDate.now());
    private final ComboBox<String> recurrenceBox = new ComboBox<>();

    private final ComboBox<String> filterTypeBox = new ComboBox<>();
    private final ComboBox<String> filterDayBox = new ComboBox<>();
    private final ComboBox<String> filterRecurrenceBox = new ComboBox<>();
    private final DatePicker filterDatePicker = new DatePicker();

    private final ComboBox<String> sortBox = new ComboBox<>();
    private final Label descriptionCounter = new Label("0 символов");

    private final TextField titleField = new TextField();
    private final TextField groupField = new TextField();
    private final TextField placeField = new TextField();
    private final TextField startField = new TextField();
    private final TextField endField = new TextField();
    private final TextField searchField = new TextField();

    private final TextArea descriptionArea = new TextArea();

    private final Label totalValue = new Label();
    private final Label educationValue = new Label();
    private final Label controlValue = new Label();
    private final Label foundValue = new Label();
    private final Label statusLabel = new Label("Готово");

    private boolean darkMode = false;
    private String currentScreen = "dashboard";
    private AppTheme theme = new AppTheme(false);
    private UiFactory ui = new UiFactory(theme);

    public TeacherNotebookView() {
        setupFormControls();
        rebuildShell();
        refreshStats();
        showDashboard();
    }

    public Parent getRoot() {
        return root;
    }

    private void rebuildShell() {
        theme = new AppTheme(darkMode);
        ui = new UiFactory(theme);

        root.setStyle(theme.appBackground());
        root.setLeft(createSidebar());
        root.setCenter(content);
    }

    private VBox createSidebar() {
        Label logo = new Label("TeacherBook");
        logo.setStyle("-fx-font-size: 22px; -fx-font-weight: 900; -fx-text-fill: white;");

        Label subtitle = new Label("Записная книжка");
        subtitle.setStyle("-fx-font-size: 12px; -fx-text-fill: #BFDBFE;");

        Button dashboard = ui.navButton("Главная");
        Button add = ui.navButton("Новая запись");
        Button demo = ui.navButton("Демо-данные");
        Button openFile = ui.navButton("Открыть файл");
        Button themeButton = ui.navButton(darkMode ? "Светлая тема" : "Тёмная тема");
        Button about = ui.navButton("О проекте");

        dashboard.setOnAction(e -> showDashboard());

        add.setOnAction(e -> {
            clearForm();
            showForm();
        });

        demo.setOnAction(e -> addDemoData());
        openFile.setOnAction(e -> openDataFile());

        themeButton.setOnAction(e -> {
            darkMode = !darkMode;
            rebuildShell();
            restoreCurrentScreen();

            Platform.runLater(() -> {
                styleTableInternals();

                styleComboInternals(filterTypeBox);
                styleComboInternals(filterDayBox);
                styleComboInternals(filterRecurrenceBox);
                styleComboInternals(sortBox);
                styleDatePickerInternals(filterDatePicker);

                styleComboInternals(typeBox);
                styleComboInternals(dayBox);
                styleComboInternals(recurrenceBox);
                styleDatePickerInternals(datePicker);
                styleTextAreaInternals(descriptionArea);
            });

            setStatus(darkMode ? "Включена тёмная тема" : "Включена светлая тема");
        });

        about.setOnAction(e -> showInfoPage());

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        statusLabel.setWrapText(true);
        statusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #DBEAFE;");

        VBox sidebar = new VBox(
                14,
                new VBox(2, logo, subtitle),
                dashboard,
                add,
                demo,
                openFile,
                themeButton,
                about,
                spacer,
                statusLabel
        );

        sidebar.setPrefWidth(220);
        sidebar.setPadding(new Insets(18));
        sidebar.setStyle(theme.sidebar());

        return sidebar;
    }

    private void showDashboard() {
        currentScreen = "dashboard";
        content.getChildren().setAll(createDashboard());
    }

    private void showForm() {
        currentScreen = "form";
        content.getChildren().setAll(createScroll(createFormPage()));
    }

    private void showInfoPage() {
        currentScreen = "info";
        content.getChildren().setAll(createScroll(createInfoPage()));
    }

    private void restoreCurrentScreen() {
        switch (currentScreen) {
            case "form" -> content.getChildren().setAll(createScroll(createFormPage()));
            case "info" -> content.getChildren().setAll(createScroll(createInfoPage()));
            default -> content.getChildren().setAll(createDashboard());
        }
    }

    private ScrollPane createScroll(Parent node) {
        ScrollPane scroll = new ScrollPane(node);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        return scroll;
    }

    private BorderPane createDashboard() {
        BorderPane page = new BorderPane();
        page.setPadding(new Insets(14));

        VBox top = new VBox(10, createTopBar(), createStatsRow(), createToolbar());
        page.setTop(top);
        page.setCenter(createTableCard());

        return page;
    }

    private HBox createTopBar() {
        Label title = new Label("Записная книжка преподавателя");
        title.setStyle(theme.title(25));

        Label subtitle = new Label("Регулярное расписание, консультации, экзамены, зачёты и мероприятия");
        subtitle.setStyle(theme.muted());

        Button addButton = ui.primaryButton("+ Добавить запись");
        addButton.setMinWidth(190);
        addButton.setOnAction(e -> {
            clearForm();
            showForm();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(16, new VBox(2, title, subtitle), spacer, addButton);
        bar.setAlignment(Pos.CENTER_LEFT);

        return bar;
    }

    private HBox createStatsRow() {
        return new HBox(
                10,
                statCard("Всего", totalValue, "#2563EB"),
                statCard("Учебные", educationValue, "#16A34A"),
                statCard("Контроль", controlValue, "#9333EA"),
                statCard("Найдено", foundValue, "#EA580C")
        );
    }

    private VBox statCard(String title, Label value, String color) {
        Label name = new Label(title);
        name.setStyle("-fx-font-size: 12px; -fx-text-fill: " + theme.mutedText() + ";");

        value.setStyle("-fx-font-size: 24px; -fx-font-weight: 900; -fx-text-fill: " + color + ";");

        VBox card = new VBox(1, name, value);
        card.setPadding(new Insets(10));
        card.setMinWidth(120);
        card.setStyle(theme.card());

        HBox.setHgrow(card, Priority.ALWAYS);

        return card;
    }

    private VBox createToolbar() {
        searchField.setPromptText("Поиск: название, группа, место, описание, регулярность...");
        searchField.setPrefHeight(36);
        searchField.setStyle(theme.input());
        searchField.textProperty().addListener((obs, oldValue, newValue) -> applyFilters());

        filterTypeBox.setPromptText("Тип: например Лекция");
        filterTypeBox.getItems().setAll(RecordType.titles());
        filterTypeBox.setStyle(theme.input());
        filterTypeBox.setPrefWidth(175);
        filterTypeBox.setOnAction(e -> applyFilters());

        filterDayBox.setPromptText("День: например Понедельник");
        filterDayBox.getItems().setAll(
                "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
        );
        filterDayBox.setStyle(theme.input());
        filterDayBox.setPrefWidth(215);
        filterDayBox.setOnAction(e -> applyFilters());

        filterDatePicker.setPromptText("Дата");
        filterDatePicker.setStyle(theme.input());
        filterDatePicker.setPrefWidth(145);
        filterDatePicker.setOnAction(e -> applyFilters());

        filterRecurrenceBox.setPromptText("Регулярность");
        filterRecurrenceBox.getItems().setAll(
                "Разово",
                "Еженедельно",
                "Каждые 2 недели",
                "Ежемесячно",
                "По будням"
        );
        filterRecurrenceBox.setStyle(theme.input());
        filterRecurrenceBox.setPrefWidth(175);
        filterRecurrenceBox.setOnAction(e -> applyFilters());

        sortBox.setPromptText("Сортировка");
        sortBox.getItems().setAll("По дате", "По времени", "По типу", "По названию", "По регулярности");
        sortBox.setStyle(theme.input());
        sortBox.setPrefWidth(170);
        sortBox.setOnAction(e -> applySort());

        Button reset = ui.secondaryButton("Сбросить");
        reset.setOnAction(e -> {
            searchField.clear();
            filterTypeBox.setValue(null);
            filterDayBox.setValue(null);
            filterDatePicker.setValue(null);
            filterRecurrenceBox.setValue(null);
            sortBox.setValue(null);
            applyFilters();
            setStatus("Фильтры очищены");
        });

        Button previousWeek = ui.secondaryButton("← Неделя");
        previousWeek.setOnAction(e -> {
            LocalDate base = filterDatePicker.getValue() == null ? LocalDate.now() : filterDatePicker.getValue();
            filterDatePicker.setValue(base.minusWeeks(1));
            applyFilters();
            setStatus("Показана предыдущая неделя");
        });

        Button today = ui.secondaryButton("Сегодня");
        today.setOnAction(e -> {
            filterDatePicker.setValue(LocalDate.now());
            applyFilters();
            setStatus("Показаны записи на сегодня");
        });

        Button nextWeek = ui.secondaryButton("Неделя →");
        nextWeek.setOnAction(e -> {
            LocalDate base = filterDatePicker.getValue() == null ? LocalDate.now() : filterDatePicker.getValue();
            filterDatePicker.setValue(base.plusWeeks(1));
            applyFilters();
            setStatus("Показана следующая неделя");
        });

        Button noPlace = ui.secondaryButton("Без аудитории");
        noPlace.setOnAction(e -> {
            filteredRecords.setPredicate(r -> r.getPlace().isBlank());
            refreshStats();
            setStatus("Показаны записи без места");
        });

        Button noGroup = ui.secondaryButton("Без группы");
        noGroup.setOnAction(e -> {
            filteredRecords.setPredicate(r -> r.getGroupName().isBlank());
            refreshStats();
            setStatus("Показаны записи без группы");
        });

        Button save = ui.primaryButton("Сохранить файл");
        save.setOnAction(e -> saveData(true));

        Button open = ui.secondaryButton("Открыть файл");
        open.setOnAction(e -> openDataFile());

        HBox row1 = new HBox(9, searchField, reset, open, save);
        row1.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(searchField, Priority.ALWAYS);

        FlowPane row2 = new FlowPane(9, 9);
        row2.setAlignment(Pos.CENTER_LEFT);
        row2.getChildren().addAll(
                filterTypeBox,
                filterDayBox,
                filterDatePicker,
                filterRecurrenceBox,
                sortBox,
                previousWeek,
                today,
                nextWeek,
                noPlace,
                noGroup
        );

        VBox toolbar = new VBox(8, row1, row2);
        toolbar.setPadding(new Insets(10));
        toolbar.setStyle(theme.card());

        Platform.runLater(() -> {
            styleComboInternals(filterTypeBox);
            styleComboInternals(filterDayBox);
            styleComboInternals(filterRecurrenceBox);
            styleComboInternals(sortBox);
            styleDatePickerInternals(filterDatePicker);
        });

        return toolbar;
    }

    private VBox createTableCard() {
        table.setItems(filteredRecords);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);

        Label emptyLabel = new Label("Пока нет записей\nДобавь новую запись или загрузи демо-данные");
        emptyLabel.setStyle("-fx-font-size: 15px; -fx-text-fill: " + theme.mutedText() + "; -fx-text-alignment: center;");
        table.setPlaceholder(emptyLabel);
        table.setStyle(theme.table());

        Platform.runLater(this::styleTableInternals);

        if (table.getColumns().isEmpty()) {
            TableColumn<TeacherRecord, String> typeCol = column("Тип", TeacherRecord::getType);

            typeCol.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);

                    if (empty || item == null) {
                        setText(null);
                    } else {
                        setText(item);
                        setStyle(isEducationType(item)
                                ? "-fx-text-fill: #22C55E; -fx-font-weight: 900;"
                                : "-fx-text-fill: #A78BFA; -fx-font-weight: 900;"
                        );
                    }
                }
            });

            table.getColumns().addAll(
                    typeCol,
                    column("День", TeacherRecord::getDayOfWeek),
                    column("Дата", TeacherRecord::getDate),
                    recurrenceColumn(),
                    column("Время", TeacherRecord::getTimeRange),
                    column("Название", TeacherRecord::getTitle),
                    column("Группа", TeacherRecord::getGroupName),
                    column("Место", TeacherRecord::getPlace)
            );
        }

        table.setRowFactory(tv -> {
            TableRow<TeacherRecord> row = new TableRow<>();

            row.setStyle(darkMode
                    ? "-fx-background-color: #111827; -fx-text-fill: #F9FAFB;"
                    : "-fx-background-color: white;"
            );

            row.setOnMouseClicked(e -> {
                if (!row.isEmpty()) {
                    fillForm(row.getItem());

                    if (e.getClickCount() == 2) {
                        showForm();
                    }
                }
            });

            return row;
        });

        ContextMenu menu = new ContextMenu();

        MenuItem editItem = new MenuItem("Редактировать");
        editItem.setOnAction(e -> editSelected());

        MenuItem duplicateItem = new MenuItem("Дублировать");
        duplicateItem.setOnAction(e -> duplicateSelected());

        MenuItem copyItem = new MenuItem("Копировать");
        copyItem.setOnAction(e -> copySelected());

        MenuItem deleteItem = new MenuItem("Удалить");
        deleteItem.setOnAction(e -> deleteSelected());

        menu.getItems().addAll(editItem, duplicateItem, copyItem, deleteItem);
        table.setContextMenu(menu);

        Button edit = ui.secondaryButton("Редактировать");
        edit.setOnAction(e -> editSelected());

        Button duplicate = ui.secondaryButton("Дублировать");
        duplicate.setOnAction(e -> duplicateSelected());

        Button copy = ui.secondaryButton("Копировать");
        copy.setOnAction(e -> copySelected());

        Button delete = ui.dangerButton("Удалить");
        delete.setOnAction(e -> deleteSelected());

        Button clearAll = ui.dangerButton("Очистить всё");
        clearAll.setOnAction(e -> clearAllRecords());

        FlowPane actions = new FlowPane(9, 9);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.getChildren().addAll(edit, duplicate, copy, delete, clearAll);

        VBox card = new VBox(10, actions, table);
        card.setPadding(new Insets(12));
        card.setStyle(theme.card());

        VBox.setVgrow(table, Priority.ALWAYS);
        BorderPane.setMargin(card, new Insets(10, 0, 0, 0));

        return card;
    }

    private VBox createFormPage() {
        VBox page = new VBox(14);
        page.setPadding(new Insets(18));

        Label title = new Label("Создание и редактирование записи");
        title.setStyle(theme.title(26));

        Label subtitle = new Label("Для регулярного расписания выбери день недели и тип повторения.");
        subtitle.setStyle(theme.muted());

        Button lectureTemplate = ui.secondaryButton("Шаблон лекции");
        lectureTemplate.setOnAction(e -> applyLectureTemplate());

        Button examTemplate = ui.secondaryButton("Шаблон экзамена");
        examTemplate.setOnAction(e -> applyExamTemplate());

        Button consultationTemplate = ui.secondaryButton("Шаблон консультации");
        consultationTemplate.setOnAction(e -> applyConsultationTemplate());

        HBox templates = new HBox(10, lectureTemplate, examTemplate, consultationTemplate);

        Button todayDate = ui.secondaryButton("Дата: сегодня");
        todayDate.setOnAction(e -> datePicker.setValue(LocalDate.now()));

        Button tomorrowDate = ui.secondaryButton("Дата: завтра");
        tomorrowDate.setOnAction(e -> datePicker.setValue(LocalDate.now().plusDays(1)));

        Button weekDate = ui.secondaryButton("Дата: через неделю");
        weekDate.setOnAction(e -> datePicker.setValue(LocalDate.now().plusDays(7)));

        HBox dateButtons = new HBox(10, todayDate, tomorrowDate, weekDate);

        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(12);
        grid.setPadding(new Insets(18));
        grid.setStyle(theme.card());

        addRow(grid, 0, "Тип записи, например Лекция", typeBox);
        addRow(grid, 1, "День недели, например Понедельник", dayBox);
        addRow(grid, 2, "Дата начала / дата события", datePicker);
        addRow(grid, 3, "Регулярность", recurrenceBox);
        addRow(grid, 4, "Название", titleField);
        addRow(grid, 5, "Группа", groupField);
        addRow(grid, 6, "Место", placeField);
        addRow(grid, 7, "Начало", startField);
        addRow(grid, 8, "Окончание", endField);

        ColumnConstraints left = new ColumnConstraints();
        left.setMinWidth(245);

        ColumnConstraints right = new ColumnConstraints();
        right.setHgrow(Priority.ALWAYS);

        grid.getColumnConstraints().setAll(left, right);

        descriptionCounter.setStyle(theme.muted());
        descriptionCounter.setText(descriptionArea.getText().length() + " символов");

        descriptionArea.textProperty().addListener((obs, oldValue, newValue) ->
                descriptionCounter.setText(descriptionArea.getText().length() + " символов")
        );

        VBox descriptionTop = new VBox(
                2,
                ui.fieldLabel("Краткое описание"),
                descriptionCounter
        );

        VBox descriptionCard = new VBox(8, descriptionTop, descriptionArea);
        descriptionCard.setPadding(new Insets(18));
        descriptionCard.setStyle(theme.card());

        Platform.runLater(() -> {
            styleComboInternals(typeBox);
            styleComboInternals(dayBox);
            styleComboInternals(recurrenceBox);
            styleDatePickerInternals(datePicker);
            styleTextAreaInternals(descriptionArea);
        });

        Button save = ui.primaryButton("Сохранить запись");
        save.setMaxWidth(Double.MAX_VALUE);
        save.setOnAction(e -> addOrUpdate());

        Button clear = ui.secondaryButton("Очистить форму");
        clear.setMaxWidth(Double.MAX_VALUE);
        clear.setOnAction(e -> clearForm());

        Button back = ui.secondaryButton("Назад");
        back.setMaxWidth(Double.MAX_VALUE);
        back.setOnAction(e -> showDashboard());

        HBox buttons = new HBox(12, save, clear, back);
        HBox.setHgrow(save, Priority.ALWAYS);
        HBox.setHgrow(clear, Priority.ALWAYS);
        HBox.setHgrow(back, Priority.ALWAYS);

        page.getChildren().addAll(title, subtitle, templates, dateButtons, grid, descriptionCard, buttons);

        return page;
    }

    private VBox createInfoPage() {
        Label title = new Label("Описание проекта");
        title.setStyle(theme.title(26));

        Label text = new Label("""
                Приложение «Записная книжка преподавателя» сохраняет расписание занятий преподавателя и дополнительные мероприятия.

                Реализовано:
                • регулярное расписание занятий;
                • отдельные мероприятия помимо занятий;
                • дата начала или дата события;
                • день недели для регулярных записей;
                • тип регулярности: разово, еженедельно, каждые 2 недели, ежемесячно, по будням;
                • время начала и окончания;
                • место проведения;
                • краткое описание;
                • поиск;
                • расширенные фильтры;
                • сохранение в файл в читаемом CSV;
                • открытие файла и загрузка данных;
                • редактирование;
                • удаление;
                • копирование;
                • дублирование;
                • сортировка;
                • контекстное меню;
                • светлая и тёмная тема;
                • адаптация под маленькое окно.
                """);

        text.setWrapText(true);
        text.setStyle("-fx-font-size: 15px; -fx-text-fill: " + theme.mainText() + "; -fx-line-spacing: 7;");

        VBox card = new VBox(14, title, text);
        card.setPadding(new Insets(22));
        card.setStyle(theme.card());

        VBox page = new VBox(card);
        page.setPadding(new Insets(18));

        return page;
    }

    private void setupFormControls() {
        typeBox.setPromptText("Например: Лекция");
        typeBox.getItems().setAll(RecordType.titles());
        typeBox.setValue("Лекция");

        dayBox.setPromptText("Например: Понедельник");
        dayBox.getItems().setAll(
                "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
        );
        dayBox.setValue("Понедельник");

        recurrenceBox.setPromptText("Например: еженедельно");
        recurrenceBox.getItems().setAll(
                "Разово",
                "Еженедельно",
                "Каждые 2 недели",
                "Ежемесячно",
                "По будням"
        );
        recurrenceBox.setValue("Разово");

        titleField.setPromptText("Например: Лекция по JavaFX");
        groupField.setPromptText("Например: ИВТ-21");
        placeField.setPromptText("Например: аудитория 305");
        startField.setPromptText("900 или 09:00");
        endField.setPromptText("1030 или 10:30");

        descriptionArea.setPromptText("Например: тема занятия, план консультации, важные детали мероприятия...");
        descriptionArea.setEditable(true);
        descriptionArea.setFocusTraversable(true);
        descriptionArea.setPrefRowCount(5);
        descriptionArea.setWrapText(true);

        installTimeAutoFormat(startField);
        installTimeAutoFormat(endField);

        ui.styleInputs(
                typeBox,
                dayBox,
                datePicker,
                recurrenceBox,
                titleField,
                groupField,
                placeField,
                startField,
                endField,
                descriptionArea
        );

        Platform.runLater(() -> {
            styleComboInternals(typeBox);
            styleComboInternals(dayBox);
            styleComboInternals(recurrenceBox);
            styleDatePickerInternals(datePicker);
            styleTextAreaInternals(descriptionArea);
        });
    }

    private void installTimeAutoFormat(TextField field) {
        field.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                field.setText(TimeUtil.normalize(field.getText()));
            }
        });
    }

    private void addOrUpdate() {
        startField.setText(TimeUtil.normalize(startField.getText()));
        endField.setText(TimeUtil.normalize(endField.getText()));

        if (!isFormValid()) {
            return;
        }

        TeacherRecord newRecord = new TeacherRecord(
                typeBox.getValue(),
                dayBox.getValue(),
                datePicker.getValue().toString(),
                recurrenceBox.getValue(),
                startField.getText().trim(),
                endField.getText().trim(),
                titleField.getText().trim(),
                groupField.getText().trim(),
                placeField.getText().trim(),
                descriptionArea.getText().trim()
        );

        TeacherRecord selected = table.getSelectionModel().getSelectedItem();

        if (selected == null) {
            records.add(newRecord);
            setStatus("Добавлена новая запись");
        } else {
            selected.updateFrom(newRecord);
            table.refresh();
            setStatus("Запись обновлена");
        }

        saveData();
        refreshStats();
        clearForm();
        showDashboard();
    }

    private boolean isFormValid() {
        if (typeBox.getValue() == null || dayBox.getValue() == null || datePicker.getValue() == null || recurrenceBox.getValue() == null) {
            showMessage("Ошибка", "Выбери тип записи, день недели, дату и регулярность.");
            return false;
        }

        if (titleField.getText().isBlank()) {
            showMessage("Ошибка", "Заполни название записи.");
            return false;
        }

        if (!TimeUtil.isValid(startField.getText()) || !TimeUtil.isValid(endField.getText())) {
            showMessage("Ошибка", "Время можно писать как 900, 0930, 09:00 или 09:30.");
            return false;
        }

        if (!TimeUtil.isEndAfterStart(startField.getText(), endField.getText())) {
            showMessage("Ошибка", "Время окончания должно быть позже времени начала.");
            return false;
        }

        return true;
    }

    private void editSelected() {
        TeacherRecord selected = table.getSelectionModel().getSelectedItem();

        if (selected != null) {
            fillForm(selected);
            showForm();
        }
    }

    private void duplicateSelected() {
        TeacherRecord r = table.getSelectionModel().getSelectedItem();

        if (r == null) return;

        records.add(new TeacherRecord(
                r.getType(),
                r.getDayOfWeek(),
                r.getDate(),
                r.getRecurrence(),
                r.getStartTime(),
                r.getEndTime(),
                r.getTitle() + " — копия",
                r.getGroupName(),
                r.getPlace(),
                r.getDescription()
        ));

        saveData();
        refreshStats();
        setStatus("Запись продублирована");
        showDashboard();
    }

    private void copySelected() {
        TeacherRecord r = table.getSelectionModel().getSelectedItem();

        if (r == null) return;

        String text = r.getType() + "\n"
                + r.getTitle() + "\n"
                + r.getDateInfo() + "\n"
                + "Регулярность: " + r.getRecurrence() + "\n"
                + r.getTimeRange() + "\n"
                + r.getGroupName() + "\n"
                + r.getPlace() + "\n"
                + r.getDescription();

        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);

        setStatus("Запись скопирована");
    }

    private void deleteSelected() {
        TeacherRecord selected = table.getSelectionModel().getSelectedItem();

        if (selected == null) return;

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Удаление");
        alert.setHeaderText(null);
        alert.setContentText("Удалить выбранную запись?");

        if (alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
            records.remove(selected);
            saveData();
            refreshStats();
            clearForm();
            setStatus("Запись удалена");
            showDashboard();
        }
    }

    private void clearAllRecords() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Очистка");
        alert.setHeaderText(null);
        alert.setContentText("Удалить все записи?");

        if (alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
            records.clear();
            saveData();
            refreshStats();
            clearForm();
            setStatus("Все записи удалены");
            showDashboard();
        }
    }

    private void addDemoData() {
        records.add(new TeacherRecord("Лекция", "Понедельник", LocalDate.now().toString(), "Еженедельно", "09:00", "10:30", "Лекция по JavaFX", "ИВТ-21", "Ауд. 305", "Основы компоновки интерфейса."));
        records.add(new TeacherRecord("Практика", "Среда", LocalDate.now().plusDays(1).toString(), "Еженедельно", "12:10", "13:40", "Практика UI/UX", "ПИ-22", "Комп. класс 204", "Работа с формами и таблицами."));
        records.add(new TeacherRecord("Консультация", "Пятница", LocalDate.now().plusDays(2).toString(), "Каждые 2 недели", "15:00", "16:00", "Консультация", "", "Кафедра", "Подготовка студентов к защите."));
        records.add(new TeacherRecord("Экзамен", "Суббота", LocalDate.now().plusDays(5).toString(), "Разово", "10:00", "12:00", "Экзамен по Java", "ИВТ-21", "Ауд. 101", "Итоговый контроль."));

        saveData();
        refreshStats();
        setStatus("Демо-данные добавлены");
        showDashboard();
    }

    private void applyLectureTemplate() {
        typeBox.setValue("Лекция");
        dayBox.setValue("Понедельник");
        datePicker.setValue(LocalDate.now());
        recurrenceBox.setValue("Еженедельно");
        titleField.setText("Лекция по дисциплине");
        groupField.setText("ИВТ-21");
        placeField.setText("Аудитория 305");
        startField.setText("09:00");
        endField.setText("10:30");
        descriptionArea.setText("Тема занятия, основные вопросы, домашнее задание.");
    }

    private void applyExamTemplate() {
        typeBox.setValue("Экзамен");
        dayBox.setValue("Суббота");
        datePicker.setValue(LocalDate.now());
        recurrenceBox.setValue("Разово");
        titleField.setText("Экзамен по дисциплине");
        groupField.setText("ИВТ-21");
        placeField.setText("Аудитория 101");
        startField.setText("10:00");
        endField.setText("12:00");
        descriptionArea.setText("Итоговый контроль знаний студентов.");
    }

    private void applyConsultationTemplate() {
        typeBox.setValue("Консультация");
        dayBox.setValue("Пятница");
        datePicker.setValue(LocalDate.now());
        recurrenceBox.setValue("Каждые 2 недели");
        titleField.setText("Консультация");
        groupField.clear();
        placeField.setText("Кафедра");
        startField.setText("15:00");
        endField.setText("16:00");
        descriptionArea.setText("Ответы на вопросы студентов, подготовка к защите.");
    }

    private void fillForm(TeacherRecord r) {
        typeBox.setValue(r.getType());
        dayBox.setValue(r.getDayOfWeek());
        recurrenceBox.setValue(r.getRecurrence().isBlank() ? "Разово" : r.getRecurrence());

        try {
            datePicker.setValue(LocalDate.parse(r.getDate()));
        } catch (Exception ignored) {
            datePicker.setValue(LocalDate.now());
        }

        titleField.setText(r.getTitle());
        groupField.setText(r.getGroupName());
        placeField.setText(r.getPlace());
        startField.setText(r.getStartTime());
        endField.setText(r.getEndTime());
        descriptionArea.setText(r.getDescription());
        descriptionCounter.setText(descriptionArea.getText().length() + " символов");
    }

    private void clearForm() {
        table.getSelectionModel().clearSelection();

        typeBox.setValue("Лекция");
        dayBox.setValue("Понедельник");
        datePicker.setValue(LocalDate.now());
        recurrenceBox.setValue("Разово");

        titleField.clear();
        groupField.clear();
        placeField.clear();
        startField.clear();
        endField.clear();
        descriptionArea.clear();
        descriptionCounter.setText("0 символов");
    }

    private void applyFilters() {
        filteredRecords.setPredicate(r -> {
            String q = searchField.getText() == null ? "" : searchField.getText().toLowerCase();

            boolean searchOk = q.isBlank()
                    || r.getType().toLowerCase().contains(q)
                    || r.getTitle().toLowerCase().contains(q)
                    || r.getGroupName().toLowerCase().contains(q)
                    || r.getPlace().toLowerCase().contains(q)
                    || r.getDescription().toLowerCase().contains(q)
                    || r.getDayOfWeek().toLowerCase().contains(q)
                    || r.getDate().toLowerCase().contains(q)
                    || r.getRecurrence().toLowerCase().contains(q);

            boolean typeOk = filterTypeBox.getValue() == null || r.getType().equals(filterTypeBox.getValue());
            boolean dayOk = filterDayBox.getValue() == null || r.getDayOfWeek().equals(filterDayBox.getValue());
            boolean recurrenceOk = filterRecurrenceBox.getValue() == null || r.getRecurrence().equals(filterRecurrenceBox.getValue());

            boolean dateOk = true;
            if (filterDatePicker.getValue() != null) {
                dateOk = occursOnDate(r, filterDatePicker.getValue());
            }

            return searchOk && typeOk && dayOk && recurrenceOk && dateOk;
        });

        refreshStats();
    }

    private boolean occursOnDate(TeacherRecord r, LocalDate selectedDate) {
        LocalDate startDate;

        try {
            startDate = LocalDate.parse(r.getDate());
        } catch (Exception e) {
            return false;
        }

        String recurrence = r.getRecurrence();
        String selectedDay = russianDayOfWeek(selectedDate);

        if ("Разово".equals(recurrence)) {
            return selectedDate.equals(startDate);
        }

        if (selectedDate.isBefore(startDate)) {
            return false;
        }

        return switch (recurrence) {
            case "Еженедельно" -> r.getDayOfWeek().equals(selectedDay);
            case "Каждые 2 недели" ->
                    r.getDayOfWeek().equals(selectedDay)
                            && ChronoUnit.WEEKS.between(startDate, selectedDate) % 2 == 0;
            case "Ежемесячно" -> selectedDate.getDayOfMonth() == startDate.getDayOfMonth();
            case "По будням" ->
                    selectedDate.getDayOfWeek() != DayOfWeek.SATURDAY
                            && selectedDate.getDayOfWeek() != DayOfWeek.SUNDAY;
            default -> selectedDate.equals(startDate);
        };
    }

    private String russianDayOfWeek(LocalDate date) {
        return switch (date.getDayOfWeek()) {
            case MONDAY -> "Понедельник";
            case TUESDAY -> "Вторник";
            case WEDNESDAY -> "Среда";
            case THURSDAY -> "Четверг";
            case FRIDAY -> "Пятница";
            case SATURDAY -> "Суббота";
            case SUNDAY -> "Воскресенье";
        };
    }

    private void applySort() {
        if (sortBox.getValue() == null) {
            return;
        }

        switch (sortBox.getValue()) {
            case "По дате" -> records.sort(Comparator.comparing(TeacherRecord::getDate));
            case "По времени" -> records.sort(Comparator.comparing(TeacherRecord::getStartTime));
            case "По типу" -> records.sort(Comparator.comparing(TeacherRecord::getType));
            case "По названию" -> records.sort(Comparator.comparing(TeacherRecord::getTitle));
            case "По регулярности" -> records.sort(Comparator.comparing(TeacherRecord::getRecurrence));
        }

        table.refresh();
        setStatus("Сортировка: " + sortBox.getValue());
    }

    private boolean isEducationType(String type) {
        return type.equals("Лекция")
                || type.equals("Практика")
                || type.equals("Лабораторная");
    }

    private boolean isControlType(String type) {
        return type.equals("Экзамен")
                || type.equals("Зачёт")
                || type.equals("Консультация");
    }

    private void refreshStats() {
        long edu = records.stream().filter(r -> isEducationType(r.getType())).count();
        long control = records.stream().filter(r -> isControlType(r.getType())).count();

        totalValue.setText(String.valueOf(records.size()));
        educationValue.setText(String.valueOf(edu));
        controlValue.setText(String.valueOf(control));
        foundValue.setText(String.valueOf(filteredRecords.size()));
    }

    private void openDataFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Открыть файл записной книжки");

        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("CSV файлы", "*.csv"),
                new FileChooser.ExtensionFilter("Текстовые файлы", "*.txt"),
                new FileChooser.ExtensionFilter("Все файлы", "*.*")
        );

        File file = chooser.showOpenDialog(root.getScene().getWindow());

        if (file == null) {
            return;
        }

        ObservableList<TeacherRecord> loaded = storage.loadFromFile(file.toPath());

        records.setAll(loaded);
        applyFilters();
        refreshStats();
        clearForm();
        showDashboard();

        setStatus("Открыт файл: " + file.getName());

        showMessage(
                "Файл открыт",
                "Данные загружены из файла:\n" + file.getName()
        );
    }

    private void saveData() {
        saveData(false);
    }

    private void saveData(boolean showDialog) {
        Path savedFile = storage.save(records);

        if (savedFile == null) {
            setStatus("Ошибка сохранения");

            if (showDialog) {
                showMessage("Ошибка", "Не удалось сохранить файл.");
            }

            return;
        }

        setStatus("Сохранено: " + savedFile.getFileName());

        if (showDialog) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Файл сохранён");
            alert.setHeaderText("Данные успешно сохранены");

            String fullPath = savedFile.toAbsolutePath().toString();

            alert.setContentText(
                    "Файл: " + savedFile.getFileName()
                            + "\n\nПолный путь:\n" + fullPath
            );

            alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
            alert.showAndWait();
        }
    }

    private TableColumn<TeacherRecord, String> recurrenceColumn() {
        TableColumn<TeacherRecord, String> col = new TableColumn<>("Регулярность");
        col.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getRecurrence()));

        col.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                    return;
                }

                String text = switch (item) {
                    case "Еженедельно" -> "🔁 " + item;
                    case "Каждые 2 недели" -> "🔂 " + item;
                    case "Ежемесячно" -> "📅 " + item;
                    case "По будням" -> "🏫 " + item;
                    default -> "• " + item;
                };

                setText(text);
                setStyle(darkMode
                        ? "-fx-text-fill: #FDE68A; -fx-font-weight: 900;"
                        : "-fx-text-fill: #B45309; -fx-font-weight: 900;"
                );
            }
        });

        return col;
    }

    private TableColumn<TeacherRecord, String> column(
            String title,
            java.util.function.Function<TeacherRecord, String> mapper
    ) {
        TableColumn<TeacherRecord, String> col = new TableColumn<>(title);
        col.setCellValueFactory(data -> new SimpleStringProperty(mapper.apply(data.getValue())));
        return col;
    }

    private void addRow(GridPane grid, int row, String label, Control control) {
        Label l = ui.fieldLabel(label);
        control.setMaxWidth(Double.MAX_VALUE);

        grid.add(l, 0, row);
        grid.add(control, 1, row);

        GridPane.setHgrow(control, Priority.ALWAYS);
    }

    private void styleTableInternals() {
        if (!darkMode) {
            table.lookupAll(".column-header").forEach(n -> n.setStyle(""));
            table.lookupAll(".column-header-background").forEach(n -> n.setStyle(""));
            table.lookupAll(".label").forEach(n -> n.setStyle(""));
            table.lookupAll(".table-row-cell").forEach(n -> n.setStyle(""));
            table.lookupAll(".table-cell").forEach(n -> n.setStyle(""));
            table.refresh();
            return;
        }

        table.lookupAll(".column-header").forEach(n ->
                n.setStyle("-fx-background-color: #1F2937; -fx-border-color: #374151;")
        );

        table.lookupAll(".column-header-background").forEach(n ->
                n.setStyle("-fx-background-color: #1F2937;")
        );

        table.lookupAll(".label").forEach(n ->
                n.setStyle("-fx-text-fill: #E5E7EB; -fx-font-weight: 800;")
        );

        table.lookupAll(".table-row-cell").forEach(n ->
                n.setStyle("-fx-background-color: #111827; -fx-text-fill: #F9FAFB;")
        );

        table.lookupAll(".table-cell").forEach(n ->
                n.setStyle("-fx-text-fill: #F9FAFB;")
        );

        table.refresh();
    }

    private void styleDatePickerInternals(DatePicker picker) {
        if (picker == null) {
            return;
        }

        if (!darkMode) {
            picker.setStyle(theme.input());
            picker.lookupAll(".text-field").forEach(n -> n.setStyle(""));
            picker.lookupAll(".arrow-button").forEach(n -> n.setStyle(""));
            picker.lookupAll(".arrow").forEach(n -> n.setStyle(""));
            return;
        }

        picker.setStyle(theme.input());

        picker.lookupAll(".text-field").forEach(n ->
                n.setStyle("""
                        -fx-background-color: #1F2937;
                        -fx-text-fill: #F9FAFB;
                        -fx-prompt-text-fill: #9CA3AF;
                        """)
        );

        picker.lookupAll(".arrow-button").forEach(n ->
                n.setStyle("""
                        -fx-background-color: #1F2937;
                        -fx-border-color: #4B5563;
                        """)
        );

        picker.lookupAll(".arrow").forEach(n ->
                n.setStyle("-fx-background-color: #F9FAFB;")
        );
    }

    private void styleComboInternals(ComboBox<String> comboBox) {
        if (comboBox == null) {
            return;
        }

        if (!darkMode) {
            comboBox.setStyle(theme.input());
            comboBox.lookupAll(".arrow-button").forEach(n -> n.setStyle(""));
            comboBox.lookupAll(".arrow").forEach(n -> n.setStyle(""));
            comboBox.lookupAll(".list-cell").forEach(n -> n.setStyle(""));
            comboBox.lookupAll(".text").forEach(n -> n.setStyle(""));
            return;
        }

        comboBox.setStyle(theme.input());

        comboBox.lookupAll(".arrow-button").forEach(n ->
                n.setStyle("-fx-background-color: #1F2937;")
        );

        comboBox.lookupAll(".arrow").forEach(n ->
                n.setStyle("-fx-background-color: #F9FAFB;")
        );

        comboBox.lookupAll(".list-cell").forEach(n ->
                n.setStyle("""
                        -fx-background-color: #1F2937;
                        -fx-text-fill: #F9FAFB;
                        """)
        );
    }

    private void styleTextAreaInternals(TextArea area) {
        if (area == null) {
            return;
        }

        if (!darkMode) {
            area.setStyle(theme.input());
            area.lookupAll(".content").forEach(n -> n.setStyle(""));
            area.lookupAll(".text").forEach(n -> n.setStyle(""));
            return;
        }

        area.setStyle(theme.input());

        area.lookupAll(".content").forEach(n ->
                n.setStyle("-fx-background-color: #1F2937;")
        );

        area.lookupAll(".text").forEach(n ->
                n.setStyle("-fx-fill: #F9FAFB;")
        );
    }

    private void setStatus(String text) {
        statusLabel.setText(text);
    }

    private void showMessage(String title, String text) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(text);
        alert.showAndWait();
    }
}