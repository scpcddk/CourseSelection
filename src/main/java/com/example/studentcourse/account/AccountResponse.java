package com.example.studentcourse.account;

import java.util.Set;

/** 管理员账号管理接口统一响应，只公开非敏感字段，绝不暴露密码哈希。 */
public record AccountResponse(
        Long id,
        String username,
        Long studentId,
        Long teacherId,
        String accountStatus,
        Set<String> roles
) {
    public AccountResponse {
        roles = Set.copyOf(roles);
    }

    public static AccountResponse from(AppUser user, Set<String> roles) {
        return new AccountResponse(
                user.getId(),
                user.getUsername(),
                user.getStudentId(),
                user.getTeacherId(),
                toApiAccountStatus(user.getAccountStatus()),
                roles
        );
    }

    private static String toApiAccountStatus(Integer code) {
        if (Integer.valueOf(1).equals(code)) {
            return "ENABLED";
        }
        if (Integer.valueOf(2).equals(code)) {
            return "DISABLED";
        }
        throw new IllegalStateException("未知账号状态码: " + code);
    }
}
