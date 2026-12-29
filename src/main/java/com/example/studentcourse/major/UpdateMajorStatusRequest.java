package com.example.studentcourse.major;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateMajorStatusRequest {

    @NotBlank(message = "目标专业状态不能为空")
    private String status;
}
