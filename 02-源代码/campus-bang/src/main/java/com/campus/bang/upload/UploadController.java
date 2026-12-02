package com.campus.bang.upload;

import com.campus.bang.common.BizException;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 图片上传。存本地磁盘，返回可直接访问的相对路径。
 *
 * 三条安全约束：
 * 1. 文件名不用用户传的，一律 UUID + 从内容类型推出的扩展名（防路径穿越）
 * 2. 不只看 Content-Type，还要校验文件头（防改扩展名伪装）
 * 3. 大小上限在应用层再判一次（Spring 的 multipart 限制是第一道）
 */
@Slf4j
@RestController
@RequestMapping("/api/upload")
@lombok.RequiredArgsConstructor
public class UploadController {

    private static final long MAX_SIZE = 5L * 1024 * 1024;

    private static final Map<String, String> ALLOWED = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif"
    );

    @Value("${app.upload.dir:./upload}")
    private String uploadDir;

    private final com.campus.bang.media.MediaService mediaService;

    @Log(title = "上传", businessType = 1)
    @PostMapping("/image")
    public R<Map<String, Object>> image(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.of(1001, "没有选到文件");
        }
        if (file.getSize() > MAX_SIZE) {
            throw BizException.of(1001, "图片不能超过 5MB");
        }

        String contentType = file.getContentType();
        String ext = contentType == null ? null : ALLOWED.get(contentType);
        if (ext == null) {
            throw BizException.of(1001, "只支持 jpg / png / webp / gif");
        }

        byte[] head = readHead(file);
        if (!looksLikeImage(head, ext)) {
            throw BizException.of(1001, "这个文件不像图片");
        }

        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;

        try {
            Path dir = Paths.get(uploadDir, month).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Path target = dir.resolve(name).normalize();
            if (!target.startsWith(dir)) {
                throw BizException.of(1001, "路径不合法");
            }
            byte[] bytes = file.getBytes();
            if ("jpg".equals(ext)) {
                // 手机照片的 EXIF 里有 GPS 与设备信息，落盘前先剥掉
                bytes = ExifStripper.stripJpeg(bytes);
            } else if ("png".equals(ext)) {
                bytes = PngMetadataStripper.strip(bytes);
            }
            Files.write(target, bytes);
        } catch (IOException e) {
            log.error("保存上传文件失败", e);
            throw BizException.of(5000, "存图失败，稍后再试");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        String url = "/upload/" + month + "/" + name;
        // 登记后才可读：默认只有上传者能看，发帖时再绑定可见性
        mediaService.register(url, com.campus.bang.common.Authz.uid());
        out.put("url", url);
        out.put("size", file.getSize());
        out.put("type", ext);
        return R.ok(out);
    }

    private byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(12);
        } catch (IOException e) {
            throw BizException.of(1001, "读不了这个文件");
        }
    }

    /** 校验文件头，挡掉「改扩展名」的伪装 */
    private boolean looksLikeImage(byte[] h, String ext) {
        if (h == null || h.length < 4) {
            return false;
        }
        return switch (ext) {
            case "jpg" -> (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            case "png" -> (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
            case "gif" -> h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8';
            case "webp" -> h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                    && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
            default -> false;
        };
    }
}
