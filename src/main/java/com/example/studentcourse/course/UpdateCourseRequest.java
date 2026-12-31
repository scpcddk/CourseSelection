package com.example.studentcourse.course;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** 局部编辑课程请求：传入哪个字段就校验并更新哪个字段。 */
@Getter
@Setter
public class UpdateCourseRequest {

    @Size(max = 100, message = "课程名称不能超过100个字符")
    private String courseName;

    private BigDecimal credits;

    @Valid
    private CourseEligibilityRequest eligibility;
}
