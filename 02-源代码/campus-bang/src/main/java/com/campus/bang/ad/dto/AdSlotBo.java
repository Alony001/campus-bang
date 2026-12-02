package com.campus.bang.ad.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/** 广告素材入参 */
@Data
public class AdSlotBo {

    @NotBlank(message = "位置不能空")
    @Pattern(regexp = "^(feed|detail|sidebar|mobile|search)$", message = "位置不在可选范围内")
    private String position;

    @NotBlank(message = "标题不能空")
    @Size(max = 60, message = "标题最多 60 字")
    private String title;

    @Size(max = 120, message = "副标题最多 120 字")
    private String subtitle;

    @Size(max = 255, message = "图片地址最多 255 字")
    private String imageUrl;

    @NotBlank(message = "跳转地址不能空")
    @Size(max = 255, message = "跳转地址最多 255 字")
    private String linkUrl;

    @Size(max = 64, message = "广告主最多 64 字")
    private String advertiser;

    @Size(max = 24, message = "品类最多 24 字")
    private String category;

    private Short enabled;
    private Short weight;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
}
