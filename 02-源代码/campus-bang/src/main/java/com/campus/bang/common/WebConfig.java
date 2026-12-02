package com.campus.bang.common;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 上传目录准备。
 *
 * 注意：这里**不再**把上传目录映射成静态资源。
 * 图片改由 MediaController 读取并按权限判定 —— 静态映射等于把文件交给所有人，
 * 圈内帖的图会「帖子看不见、图片却能打开」。
 */
@Slf4j
@Configuration
public class WebConfig {

    @Value("${app.upload.dir:./upload}")
    private String uploadDir;

    @PostConstruct
    public void prepare() {
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
            log.info("上传目录: {}（由 /upload/** 按权限读取）", dir);
        } catch (IOException e) {
            log.warn("创建上传目录失败: {}", dir, e);
        }
    }
}
