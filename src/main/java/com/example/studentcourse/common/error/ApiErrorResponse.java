package com.example.studentcourse.common.error;

import java.time.Instant;
import java.util.List;

/** 统一失败响应体，字段约定对齐 API 接口设计 §1.2 与 TD-06。 */
public record ApiErrorResponse(
        String code,
        String message,
        List<FieldErrorItem> errors,
        Instant timestamp
) {
    public ApiErrorResponse {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public record FieldErrorItem(String field, String reason) {}

    public static ApiErrorResponse of(ErrorCode errorCode, String message, Instant timestamp) {
        return new ApiErrorResponse(errorCode.name(), message, List.of(), timestamp);
    }

    public static ApiErrorResponse of(
            ErrorCode errorCode,
            String message,
            List<FieldErrorItem> errors,
            Instant timestamp
    ) {
        return new ApiErrorResponse(errorCode.name(), message, errors, timestamp);
    }
}
