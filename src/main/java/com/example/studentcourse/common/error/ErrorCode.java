package com.example.studentcourse.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_ARGUMENT(HttpStatus.BAD_REQUEST, "请求参数不合法"),
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "请先登录"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "无权执行该操作"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "请求的资源不存在"),
    CONFLICT(HttpStatus.CONFLICT, "当前状态或业务规则冲突"),
    ROLE_NOT_GRANTED(HttpStatus.FORBIDDEN, "未授予该角色或角色已被撤销"),
    ACTIVE_ROLE_REQUIRED(HttpStatus.CONFLICT, "当前账号没有可用的活跃角色"),
    SELF_APPROVAL_FORBIDDEN(HttpStatus.FORBIDDEN, "不能对自己执行该管理操作"),
    ROLE_ASSIGNMENT_CONFLICT(HttpStatus.CONFLICT, "角色组合或档案绑定冲突"),
    ELIGIBILITY_CONFIG_CONFLICT(HttpStatus.BAD_REQUEST, "选课范围配置冲突：不限时不得同时指定允许列表"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
