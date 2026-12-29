package com.example.studentcourse.major;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateMajorRequest {

    @NotBlank(message = "专业编号不能为空")
    @Size(max = 32, message = "专业编号不能超过32个字符")
    private String majorCode;

    @NotBlank(message = "专业名称不能为空")
    @Size(max = 100, message = "专业名称不能超过100个字符")
    private String majorName;
}
