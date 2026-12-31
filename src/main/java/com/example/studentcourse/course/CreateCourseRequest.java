package com.example.studentcourse.course;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class CreateCourseRequest {

    @NotBlank(message = "课程编号不能为空")
    @Size(max = 32, message = "课程编号不能超过32个字符")
    private String courseCode;

    @NotBlank(message = "课程名称不能为空")
    @Size(max = 100, message = "课程名称不能超过100个字符")
    private String courseName;

    @NotNull(message = "学分不能为空")
    private BigDecimal credits;

    /** 省略时默认专业与入学年级均不限。 */
    @Valid
    private CourseEligibilityRequest eligibility;
}
