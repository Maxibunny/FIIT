package uiux.lab.util;

import java.time.LocalTime;

public class TimeUtil {

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }

        String digits = raw.replaceAll("[^0-9]", "");

        if (digits.isBlank()) {
            return "";
        }

        if (digits.length() == 1) {
            digits = "0" + digits + "00";
        } else if (digits.length() == 2) {
            digits = digits + "00";
        } else if (digits.length() == 3) {
            digits = "0" + digits;
        } else if (digits.length() > 4) {
            digits = digits.substring(0, 4);
        }

        String hours = digits.substring(0, 2);
        String minutes = digits.substring(2, 4);

        return hours + ":" + minutes;
    }

    public static boolean isValid(String time) {
        return time != null && time.matches("([01]\\d|2[0-3]):[0-5]\\d");
    }

    public static boolean isEndAfterStart(String start, String end) {
        if (!isValid(start) || !isValid(end)) {
            return false;
        }

        return LocalTime.parse(end).isAfter(LocalTime.parse(start));
    }
}