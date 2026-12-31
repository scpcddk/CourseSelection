package com.example.studentcourse.course;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class Course {

    private Long id;
    private String courseCode;
    private String courseName;
    /** 0.5 ~ 99.5，步长 0.5（CHG-099）。 */
    private BigDecimal credits;
    /** 1=启用，2=停用。 */
    private Integer status;
    /** 0=从未建班，1=曾经建班（为 1 后学分永久冻结）。 */
    private Integer usedForSection;
    /** 1=不限专业，0=仅允许 course_allowed_major 中的专业。 */
    private Integer allMajorsAllowed;
    /** 1=不限入学年级，0=仅允许 course_allowed_entry_year 中的年级。 */
    private Integer allEntryYearsAllowed;
}
