package com.examiq.planner;

import java.time.LocalDateTime;
import java.util.List;

/** Response bodies. Field names follow the objects study-planner.html already uses. */
public final class PlannerDtos {
    private PlannerDtos() {}

    public record SessionDto(Long id, int day, String subject, String topic, String type,
                             String startTime, String endTime, LocalDateTime createdAt, LocalDateTime updatedAt) {
        static SessionDto of(StudySession s) {
            return new SessionDto(s.id, s.dayOfWeek, s.subject, s.topic, s.sessionType,
                    s.startTime, s.endTime, s.createdAt, s.updatedAt);
        }
    }

    public record TaskDto(Long id, String date, String text, boolean done,
                          LocalDateTime createdAt, LocalDateTime updatedAt) {
        static TaskDto of(TodoTask t) {
            return new TaskDto(t.id, t.taskDate.toString(), t.taskText, t.done, t.createdAt, t.updatedAt);
        }
    }

    public record DayDto(List<TaskDto> tasks, List<String> priorities, String notes) {}

    public record DatedSessions(String date, int day, List<SessionDto> sessions) {}

    public record PreferenceDto(String timetableTheme, String todoTheme) {}
}
