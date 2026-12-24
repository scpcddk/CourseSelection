package com.example.studentcourse.student;

import java.time.LocalDateTime;

/** 记录一次实际发生的学籍变更，变更时间按 UTC 保存。 */
public record StudentStatusEvent(
        Long studentId,
        int oldStatus,
        int newStatus,
        String reason,
        Long operatorUserId,
        LocalDateTime changedAt
) {
}
