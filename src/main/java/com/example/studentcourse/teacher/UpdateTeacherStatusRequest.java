package com.example.studentcourse.teacher;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateTeacherStatusRequest {

    @NotBlank(message = "目标教师状态不能为空")
    private String status;
}
