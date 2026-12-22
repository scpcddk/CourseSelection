package com.example.studentcourse.student;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ChangeEnrollmentStatusRequest {

    @NotBlank(message = "目标学籍状态不能为空")
    private String newStatus;

    @NotBlank(message = "变更原因不能为空")
    @Size(max = 255, message = "变更原因不能超过 255 个字符")
    private String reason;
}
