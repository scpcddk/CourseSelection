package com.example.studentcourse.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ChangeRoleRequest {

    @NotBlank(message = "角色不能为空")
    private String roleCode;

    @NotBlank(message = "变更动作不能为空")
    private String action;

    @NotBlank(message = "变更原因不能为空")
    @Size(max = 255, message = "变更原因不能超过255个字符")
    private String reason;
}
