package com.example.studentcourse.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.Set;

@Getter
@Setter
public class CreateAccountRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(max = 64, message = "用户名不能超过64个字符")
    private String username;

    @NotBlank(message = "初始密码不能为空")
    @Size(min = 8, max = 72, message = "密码长度须在8到72个字符之间")
    private String password;

    private Long studentId;

    private Long teacherId;

    @NotEmpty(message = "至少需要授予一个角色")
    private Set<String> roles;
}
