package com.example.studentcourse.course;

import java.math.BigDecimal;
import java.util.List;

/** 课程接口统一响应，包含基本信息、冻结标记及选课范围配置。 */
public record CourseResponse(
        Long id,
        String courseCode,
        String courseName,
        BigDecimal credits,
        String status,
        boolean usedForSection,
        EligibilityResponse eligibility
) {
    public record EligibilityResponse(
            boolean allMajorsAllowed,
            List<Long> allowedMajorIds,
            boolean allEntryYearsAllowed,
            List<Integer> allowedEntryYears
    ) {
        public EligibilityResponse {
            allowedMajorIds = allowedMajorIds == null ? List.of() : List.copyOf(allowedMajorIds);
            allowedEntryYears = allowedEntryYears == null ? List.of() : List.copyOf(allowedEntryYears);
        }
    }

    public static CourseResponse from(
            Course course,
            List<Long> allowedMajorIds,
            List<Integer> allowedEntryYears
    ) {
        return new CourseResponse(
                course.getId(),
                course.getCourseCode(),
                course.getCourseName(),
                course.getCredits(),
                toApiStatus(course.getStatus()),
                Integer.valueOf(1).equals(course.getUsedForSection()),
                new EligibilityResponse(
                        Integer.valueOf(1).equals(course.getAllMajorsAllowed()),
                        allowedMajorIds,
                        Integer.valueOf(1).equals(course.getAllEntryYearsAllowed()),
                        allowedEntryYears
                )
        );
    }

    private static String toApiStatus(Integer code) {
        if (Integer.valueOf(1).equals(code)) {
            return "ENABLED";
        }
        if (Integer.valueOf(2).equals(code)) {
            return "DISABLED";
        }
        throw new IllegalStateException("未知课程状态码: " + code);
    }
}
