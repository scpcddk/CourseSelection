package com.example.studentcourse.account;

import java.util.Set;

/** roles 是登录时的角色快照，activeRole 表示本次会话正在使用的角色。 */
public record LoginIdentity(Long userId, Set<String> roles, String activeRole) {

    public LoginIdentity {
        roles = Set.copyOf(roles);
    }
}
