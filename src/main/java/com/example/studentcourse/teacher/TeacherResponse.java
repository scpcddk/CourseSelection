package com.example.studentcourse.teacher;

/** 教师接口统一响应，将数据库状态码转换为约定枚举字符串。 */
public record TeacherResponse(
        Long id,
        String teacherNo,
        String name,
        String status
) {
    public static TeacherResponse from(Teacher teacher) {
        return new TeacherResponse(
                teacher.getId(),
                teacher.getTeacherNo(),
                teacher.getName(),
                toApiStatus(teacher.getStatus())
        );
    }

    private static String toApiStatus(Integer code) {
        if (Integer.valueOf(1).equals(code)) {
            return "ENABLED";
        }
        if (Integer.valueOf(2).equals(code)) {
            return "DISABLED";
        }
        throw new IllegalStateException("未知教师状态码: " + code);
    }
}
