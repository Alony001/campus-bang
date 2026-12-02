package com.campus.bang.media;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Map;

/**
 * 图片读取入口，取代原来的静态资源映射。
 *
 * 为什么不能直接静态映射：/upload/** 一旦交给 ResourceHandler，
 * 权限就只能靠「URL 猜不到」，链接一转发就失效。圈内帖的图尤其不能这样。
 *
 * 鉴权方式：页面里的 <img> 发不出自定义请求头，所以除了 Authorization 头，
 * 也接受登录时下发的 HttpOnly Cookie。这里只做 GET 读取，不改变任何状态。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class MediaController {

    private static final String COOKIE = "campus_media";
    private static final String PREFIX = "/upload/";
    private static final Map<String, MediaType> TYPES = Map.of(
            "png", MediaType.IMAGE_PNG,
            "jpg", MediaType.IMAGE_JPEG,
            "jpeg", MediaType.IMAGE_JPEG,
            "webp", MediaType.parseMediaType("image/webp"),
            "gif", MediaType.IMAGE_GIF
    );

    private final MediaService mediaService;

    @Value("${app.upload.dir:./upload}")
    private String uploadDir;

    @GetMapping("/upload/**")
    public ResponseEntity<Resource> read(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        if (!uri.startsWith(PREFIX)) {
            return notFound();
        }
        String relative = uri.substring(PREFIX.length());

        // 只允许「目录/文件名」，不允许任何上跳
        if (relative.isBlank() || relative.contains("..") || relative.contains("\\") || relative.startsWith("/")) {
            return notFound();
        }

        Media media = mediaService.findByPath(PREFIX + relative);
        if (media == null) {
            return notFound();
        }

        MediaService.Viewer viewer = mediaService.resolve(tokenOf(request));
        if (!mediaService.canRead(media, viewer)) {
            return notFound();
        }

        Path base = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path file = base.resolve(relative).normalize();
        if (!file.startsWith(base) || !Files.isRegularFile(file)) {
            return notFound();
        }

        String ext = relative.substring(relative.lastIndexOf('.') + 1).toLowerCase();
        MediaType type = TYPES.getOrDefault(ext, MediaType.APPLICATION_OCTET_STREAM);
        boolean isPublic = media.getVisibility() != null && media.getVisibility() == Media.PUBLIC;

        // 头直接写在响应上，不放进 ResponseEntity：
        // 返回 Resource 时由 ResourceHttpMessageConverter 直接写流，
        // 放在 ResponseEntity 里的自定义头在实测中会被吞掉（nosniff 断言失败就是这么来的）。
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", "default-src 'none'; sandbox");
        response.setHeader(HttpHeaders.CACHE_CONTROL,
                isPublic ? "public, max-age=31536000, immutable" : "private, max-age=300");

        return ResponseEntity.ok()
                .contentType(type)
                .body(new FileSystemResource(file));
    }

    /** 先看请求头，再看 Cookie。两处都没有就是游客 */
    private static String tokenOf(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (COOKIE.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue().trim();
                }
            }
        }
        return null;
    }

    /** 不存在与无权限统一返回 404：403 会暴露「文件确实存在」 */
    private static ResponseEntity<Resource> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }
}
