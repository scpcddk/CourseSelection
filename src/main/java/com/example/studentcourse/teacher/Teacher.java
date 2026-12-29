package com.example.studentcourse.teacher;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Teacher {

    private Long id;
    private String teacherNo;
    private String name;
    /** 1=启用，2=停用。 */
    private Integer status;
}
