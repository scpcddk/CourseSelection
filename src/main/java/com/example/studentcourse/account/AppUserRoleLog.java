package com.example.studentcourse.account;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 对应 app_user_role_log 表，记录每次角色授予或撤销的审计流水。 */
@Getter
@Setter
public class AppUserRoleLog {

    private Long id;
    private Long userId;
    private String roleCode;
    private String action;
    private Long operatorId;
    private LocalDateTime operatedAt;
    private String reason;

    public AppUserRoleLog() {}

    public AppUserRoleLog(
            Long userId,
            String roleCode,
            String action,
            Long operatorId,
            LocalDateTime operatedAt,
            String reason
    ) {
        this.userId = userId;
        this.roleCode = roleCode;
        this.action = action;
        this.operatorId = operatorId;
        this.operatedAt = operatedAt;
        this.reason = reason;
    }
}
