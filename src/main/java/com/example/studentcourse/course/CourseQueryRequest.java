package com.example.studentcourse.course;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CourseQueryRequest {

    @Size(max = 32, message = "课程编号不能超过32个字符")
    private String courseCode;

    @Size(max = 100, message = "课程名称不能超过100个字符")
    private String courseName;

    private String status;

    @NotNull
    @Min(value = 1, message = "页码不能小于1")
    private Integer page = 1;

    @NotNull
    @Min(value = 1, message = "每页数量不能小于1")
    @Max(value = 100, message = "每页数量不能超过100")
    private Integer size = 20;
}
