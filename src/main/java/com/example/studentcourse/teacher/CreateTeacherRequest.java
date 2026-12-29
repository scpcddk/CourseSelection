package com.example.studentcourse.teacher;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateTeacherRequest {

    @NotBlank(message = "教师工号不能为空")
    @Size(max = 32, message = "教师工号不能超过32个字符")
    private String teacherNo;

    @NotBlank(message = "教师姓名不能为空")
    @Size(max = 100, message = "教师姓名不能超过100个字符")
    private String name;
}
