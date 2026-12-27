package com.example.studentcourse.account;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SwitchRoleRequest {

    @NotBlank(message = "目标角色不能为空")
    private String activeRole;
}
