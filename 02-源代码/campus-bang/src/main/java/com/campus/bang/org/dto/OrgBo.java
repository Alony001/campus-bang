package com.campus.bang.org.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 组织入参 */
@Data
public class OrgBo {

    @NotBlank(message = "起个名字")
    @Size(max = 50, message = "名字最多 50 字")
    private String name;

    @NotBlank(message = "选一个类型")
    @Pattern(regexp = "^(class|course|club)$", message = "类型只能是班级、课程或社团")
    private String orgType;

    @Size(max = 200, message = "简介最多 200 字")
    private String intro;

    /** 0 自由加入 1 需审核 */
    @Min(value = 0, message = "加入方式只能是 0 或 1")
    @Max(value = 1, message = "加入方式只能是 0 或 1")
    private Short joinType;
}
