package com.example.studentcourse.major;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Major {

    private Long id;
    private String majorCode;
    private String majorName;
    /** 1=正常招生，2=暂停招生，3=已撤销（终态）。 */
    private Integer status;
}
