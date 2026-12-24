package com.example.studentcourse.student;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 学生列表的可选筛选条件和分页参数，页码从 1 开始。 */
@Getter
@Setter
public class StudentQueryRequest {

    @Pattern(regexp = "[0-9]{8}", message = "学号必须为8位数字")
    private String studentNo;

    @Size(max = 100, message = "姓名不能超过100个字符")
    private String name;

    private Long majorId;

    private Integer entryYear;

    private String enrollmentStatus;

    @NotNull
    @Min(value = 1, message = "页码不能小于1")
    private Integer page = 1;

    @NotNull
    @Min(value = 1, message = "每页数量不能小于1")
    @Max(value = 100, message = "每页数量不能超过100")
    private Integer size = 20;
}
