package uiux.lab.storage;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import uiux.lab.model.TeacherRecord;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

public class RecordStorage {

    private final Path dataDir = Path.of("teacher_notebook_saves");

    public ObservableList<TeacherRecord> load() {
        try {
            Files.createDirectories(dataDir);
        } catch (Exception ignored) {
        }

        return FXCollections.observableArrayList();
    }

    public ObservableList<TeacherRecord> loadFromFile(Path file) {
        ObservableList<TeacherRecord> records = FXCollections.observableArrayList();

        if (file == null || !Files.exists(file)) {
            return records;
        }

        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("Тип записи;")) {
                    continue;
                }

                String[] p = line.split(";", -1);

                if (p.length == 10) {
                    records.add(new TeacherRecord(
                            value(p[0]),
                            value(p[1]),
                            value(p[2]),
                            value(p[3]),
                            value(p[4]),
                            value(p[5]),
                            value(p[6]),
                            value(p[7]),
                            value(p[8]),
                            value(p[9])
                    ));
                }

                if (p.length == 9) {
                    records.add(new TeacherRecord(
                            value(p[0]),
                            value(p[1]),
                            value(p[2]),
                            "Разово",
                            value(p[3]),
                            value(p[4]),
                            value(p[5]),
                            value(p[6]),
                            value(p[7]),
                            value(p[8])
                    ));
                }
            }
        } catch (Exception ignored) {
        }

        return records;
    }

    public Path save(ObservableList<TeacherRecord> records) {
        try {
            Files.createDirectories(dataDir);

            String fileName = "teacher_notebook_data_"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss"))
                    + ".csv";

            Path file = dataDir.resolve(fileName);

            try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                writer.write('\uFEFF');

                writer.write("Тип записи;День недели;Дата;Регулярность;Начало;Окончание;Название;Группа;Место;Описание");
                writer.newLine();

                for (TeacherRecord r : records) {
                    writer.write(String.join(";",
                            clean(r.getType()),
                            clean(r.getDayOfWeek()),
                            clean(r.getDate()),
                            clean(r.getRecurrence()),
                            clean(r.getStartTime()),
                            clean(r.getEndTime()),
                            clean(r.getTitle()),
                            clean(r.getGroupName()),
                            clean(r.getPlace()),
                            clean(r.getDescription())
                    ));
                    writer.newLine();
                }
            }

            return file;
        } catch (Exception e) {
            return null;
        }
    }

    private String clean(String text) {
        if (text == null) {
            return "";
        }

        return text
                .replace(";", ",")
                .replace("\n", " ")
                .replace("\r", " ")
                .trim();
    }

    private String value(String text) {
        if (text == null) {
            return "";
        }

        String trimmed = text.trim();

        if (trimmed.startsWith("\uFEFF")) {
            trimmed = trimmed.substring(1);
        }

        try {
            if (trimmed.matches("[A-Za-z0-9+/=]+") && trimmed.length() > 8) {
                return new String(Base64.getDecoder().decode(trimmed), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }

        return trimmed;
    }
}