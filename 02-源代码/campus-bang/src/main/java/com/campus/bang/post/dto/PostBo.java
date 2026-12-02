package com.campus.bang.post.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PostBo {

    @NotBlank(message = "请选择板块")
    @Pattern(regexp = "^(lost|trade|team|course|news)$", message = "请选择有效板块")
    private String boardCode;

    @Size(max = 32, message = "分类最多 32 字")
    private String category;

    @NotBlank(message = "给这件事起个标题")
    @Size(max = 100, message = "标题最多 100 字")
    private String title;

    @NotBlank(message = "说说具体情况")
    @Size(max = 5000, message = "正文最多 5000 字")
    private String content;

    @Size(max = 255, message = "封面地址最多 255 字")
    private String coverImage;

    /** 配图，最多三张。第一张会同步成 coverImage（列表卡片只用一张图） */
    @Size(max = 3, message = "最多三张图")
    private java.util.List<@Size(max = 255, message = "图片地址最多 255 字") String> images;

    /** 发到某个组织：非空即圈内帖，不进广场与搜索 */
    private Long orgId;

    private LocalDateTime deadline;

    @Min(value = 1, message = "人数至少为 1")
    private Short capacity;
}
