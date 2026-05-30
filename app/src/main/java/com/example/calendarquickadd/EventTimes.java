package com.example.calendarquickadd;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

final class EventTimes {
    final boolean allDay;
    final long startMillis;
    final long endMillis;
    final LocalDate startDate;
    final LocalDate endDate;
    final LocalDateTime startDateTime;
    final LocalDateTime endDateTime;

    private EventTimes(
            boolean allDay,
            long startMillis,
            long endMillis,
            LocalDate startDate,
            LocalDate endDate,
            LocalDateTime startDateTime,
            LocalDateTime endDateTime
    ) {
        this.allDay = allDay;
        this.startMillis = startMillis;
        this.endMillis = endMillis;
        this.startDate = startDate;
        this.endDate = endDate;
        this.startDateTime = startDateTime;
        this.endDateTime = endDateTime;
    }

    static EventTimes from(String rawStart, String rawEnd, boolean allDay) {
        String start = cleanDate(rawStart);
        String end = cleanDate(rawEnd);
        if (start.isEmpty()) {
            throw new IllegalArgumentException("Start date or time is required.");
        }

        ZoneId zone = ZoneId.systemDefault();
        if (allDay || isDateOnly(start)) {
            LocalDate startDate = parseDate(start);
            LocalDate endDate = end.isEmpty() ? startDate.plusDays(1) : parseDate(end);
            if (!endDate.isAfter(startDate)) {
                endDate = startDate.plusDays(1);
            }
            long startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli();
            long endMillis = endDate.atStartOfDay(zone).toInstant().toEpochMilli();
            return new EventTimes(true, startMillis, endMillis, startDate, endDate, null, null);
        }

        LocalDateTime startDateTime = parseDateTime(start);
        LocalDateTime endDateTime = end.isEmpty()
                ? startDateTime.plusHours(1)
                : parseDateTime(end);
        if (!endDateTime.isAfter(startDateTime)) {
            endDateTime = startDateTime.plusHours(1);
        }
        long startMillis = startDateTime.atZone(zone).toInstant().toEpochMilli();
        long endMillis = endDateTime.atZone(zone).toInstant().toEpochMilli();
        return new EventTimes(false, startMillis, endMillis, null, null, startDateTime, endDateTime);
    }

    String toGoogleDates() {
        if (allDay) {
            DateTimeFormatter date = DateTimeFormatter.BASIC_ISO_DATE;
            return startDate.format(date) + "/" + endDate.format(date);
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        return startDateTime.format(formatter) + "/" + endDateTime.format(formatter);
    }

    private static String cleanDate(String value) {
        return value == null ? "" : value.trim().replace(' ', 'T');
    }

    private static boolean isDateOnly(String value) {
        return value.length() == 10 && value.charAt(4) == '-' && value.charAt(7) == '-';
    }

    private static LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value.substring(0, 10));
        } catch (Exception e) {
            throw new IllegalArgumentException("Use date format yyyy-MM-dd for all-day events.");
        }
    }

    private static LocalDateTime parseDateTime(String value) {
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            try {
                LocalDate date = LocalDate.parse(value);
                return date.atTime(9, 0);
            } catch (Exception ignored) {
                throw new IllegalArgumentException("Use datetime format yyyy-MM-ddTHH:mm.");
            }
        }
    }
}
