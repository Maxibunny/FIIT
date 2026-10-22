package uiux.lab.model;

public enum RecordType {
    LECTURE("Лекция"),
    PRACTICE("Практика"),
    LAB("Лабораторная"),
    CONSULTATION("Консультация"),
    EXAM("Экзамен"),
    CREDIT("Зачёт"),
    MEETING("Собрание"),
    CONFERENCE("Конференция"),
    EVENT("Мероприятие"),
    OTHER("Другое");

    private final String title;

    RecordType(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    public static String[] titles() {
        RecordType[] values = values();
        String[] result = new String[values.length];

        for (int i = 0; i < values.length; i++) {
            result[i] = values[i].title;
        }

        return result;
    }
}