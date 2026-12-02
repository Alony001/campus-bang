package com.campus.bang.tool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 课表 CSV 导入入参。
 * mode=replace 先清空本人的课表再写（默认，重复导入不会翻倍）；
 * mode=append 只追加，同名同格的会被跳过并计入 skipped。
 */
@Data
public class TimetableImportBo {

    @NotBlank(message = "CSV 内容是空的")
    @Size(max = 20000, message = "CSV 太大，一次最多 2 万字")
    private String csv;

    private String mode;
}
