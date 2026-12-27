package com.example.studentcourse.account;

import java.util.Set;

/** GET /api/v1/me 返回的当前登录用户概况，不包含任何密码哈希。 */
public record CurrentUserResponse(
        Long userId,
        String username,
        Long studentId,
        Long teacherId,
        Set<String> roles,
        String activeRole
) {
    public CurrentUserResponse {
        roles = Set.copyOf(roles);
    }
}
