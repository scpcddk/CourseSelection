package com.example.studentcourse.account;

import lombok.Getter;
import lombok.Setter;

/** 认证查询包含密码哈希，避免将整个对象写入日志或接口响应。 */
@Getter
@Setter
public class AppUser {

    private Long id;
    private String username;
    private String passwordHash;
    private Long studentId;
    private Long teacherId;
    private Integer accountStatus;
}
