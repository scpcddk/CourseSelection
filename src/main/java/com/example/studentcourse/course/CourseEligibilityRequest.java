package com.example.studentcourse.course;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 课程选课范围配置（TD-08 四项组合规则）。 */
@Getter
@Setter
public class CourseEligibilityRequest {

    @NotNull(message = "allMajorsAllowed 不能为空")
    private Boolean allMajorsAllowed;

    private List<Long> allowedMajorIds;

    @NotNull(message = "allEntryYearsAllowed 不能为空")
    private Boolean allEntryYearsAllowed;

    private List<Integer> allowedEntryYears;
}
