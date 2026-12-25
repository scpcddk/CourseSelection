package com.example.studentcourse.student;

/**
 * 管理员接口统一使用的学生响应对象。
 * 只公开约定字段，学籍状态使用 API 字符串编码。
 */
public record StudentResponse(
        Long id,
        String studentNo,
        String name,
        Long majorId,
        Integer entryYear,
        String enrollmentStatus
) {

    public static StudentResponse from(Student student) {
        return new StudentResponse(
                student.getId(),
                student.getStudentNo(),
                student.getName(),
                student.getMajorId(),
                student.getEntryYear(),
                toApiEnrollmentStatus(student.getEnrollmentStatus())
        );
    }

    private static String toApiEnrollmentStatus(int code) {
        return switch (code) {
            case 1 -> "NORMAL";
            case 2 -> "GRADUATED";
            case 3 -> "SUSPENDED";
            case 4 -> "WITHDRAWN";
            default -> throw new IllegalStateException(
                    "未知学籍状态码: " + code);
        };
    }
}
