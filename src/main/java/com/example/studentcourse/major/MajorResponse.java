package com.example.studentcourse.major;

/** 专业接口统一响应，将数据库状态码转换为约定枚举字符串。 */
public record MajorResponse(
        Long id,
        String majorCode,
        String majorName,
        String status
) {
    public static MajorResponse from(Major major) {
        return new MajorResponse(
                major.getId(),
                major.getMajorCode(),
                major.getMajorName(),
                toApiStatus(major.getStatus())
        );
    }

    private static String toApiStatus(Integer code) {
        if (Integer.valueOf(1).equals(code)) {
            return "RECRUITING";
        }
        if (Integer.valueOf(2).equals(code)) {
            return "SUSPENDED";
        }
        if (Integer.valueOf(3).equals(code)) {
            return "REVOKED";
        }
        throw new IllegalStateException("未知专业状态码: " + code);
    }
}
