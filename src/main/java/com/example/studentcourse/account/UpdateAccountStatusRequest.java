package com.example.studentcourse.account;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateAccountStatusRequest {

    @NotBlank(message = "账号状态不能为空")
    private String accountStatus;
}
