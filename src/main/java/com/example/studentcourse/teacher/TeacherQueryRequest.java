package com.example.studentcourse.teacher;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TeacherQueryRequest {

    @Size(max = 32, message = "教师工号不能超过32个字符")
    private String teacherNo;

    @Size(max = 100, message = "教师姓名不能超过100个字符")
    private String name;

    private String status;

    @NotNull
    @Min(value = 1, message = "页码不能小于1")
    private Integer page = 1;

    @NotNull
    @Min(value = 1, message = "每页数量不能小于1")
    @Max(value = 100, message = "每页数量不能超过100")
    private Integer size = 20;
}
