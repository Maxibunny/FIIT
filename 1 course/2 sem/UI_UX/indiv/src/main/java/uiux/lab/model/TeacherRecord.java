package uiux.lab.model;

public class TeacherRecord {
    private String type;
    private String dayOfWeek;
    private String date;
    private String recurrence;
    private String startTime;
    private String endTime;
    private String title;
    private String groupName;
    private String place;
    private String description;

    public TeacherRecord(
            String type,
            String dayOfWeek,
            String date,
            String recurrence,
            String startTime,
            String endTime,
            String title,
            String groupName,
            String place,
            String description
    ) {
        this.type = safe(type);
        this.dayOfWeek = safe(dayOfWeek);
        this.date = safe(date);
        this.recurrence = safe(recurrence);
        this.startTime = safe(startTime);
        this.endTime = safe(endTime);
        this.title = safe(title);
        this.groupName = safe(groupName);
        this.place = safe(place);
        this.description = safe(description);
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public String getType() {
        return type;
    }

    public String getDayOfWeek() {
        return dayOfWeek;
    }

    public String getDate() {
        return date;
    }

    public String getRecurrence() {
        return recurrence;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public String getTitle() {
        return title;
    }

    public String getGroupName() {
        return groupName;
    }

    public String getPlace() {
        return place;
    }

    public String getDescription() {
        return description;
    }

    public String getTimeRange() {
        return startTime + " — " + endTime;
    }

    public String getDateInfo() {
        return dayOfWeek + ", " + date;
    }

    public void updateFrom(TeacherRecord other) {
        this.type = other.type;
        this.dayOfWeek = other.dayOfWeek;
        this.date = other.date;
        this.recurrence = other.recurrence;
        this.startTime = other.startTime;
        this.endTime = other.endTime;
        this.title = other.title;
        this.groupName = other.groupName;
        this.place = other.place;
        this.description = other.description;
    }
}