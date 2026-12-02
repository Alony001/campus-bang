package com.campus.bang.upload;

import java.io.ByteArrayOutputStream;

/**
 * JPEG 元数据剥离。
 *
 * 手机拍的照片带 EXIF，里面常有 GPS 坐标、设备型号、拍摄时间。
 * 用户上传一张「宿舍楼下拍的教材照」，等于把住址发给全校。
 * 这里在落盘前把 APP1—APP15 与 COM 段整段丢掉，只保留 JFIF 与图像数据。
 *
 * 只处理 JPEG：PNG/WebP 的元数据段结构不同，本项目先拒收带文本块的 PNG 由内容审核兜底，
 * 这一点记在 OPERATIONS.md 的待办里，不假装已经覆盖。
 */
public final class ExifStripper {

    private ExifStripper() {
    }

    public static byte[] stripJpeg(byte[] in) {
        if (in == null || in.length < 4 || (in[0] & 0xFF) != 0xFF || (in[1] & 0xFF) != 0xD8) {
            return in;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(0xFF);
        out.write(0xD8);

        int i = 2;
        while (i + 1 < in.length) {
            if ((in[i] & 0xFF) != 0xFF) {
                // 进入熵编码数据或异常结构，剩余部分原样保留
                out.write(in, i, in.length - i);
                return out.toByteArray();
            }
            int marker = in[i + 1] & 0xFF;
            if (marker == 0xD9) {
                out.write(0xFF);
                out.write(0xD9);
                return out.toByteArray();
            }
            if (marker == 0xDA) {
                out.write(in, i, in.length - i);
                return out.toByteArray();
            }
            if (marker == 0xFF) {
                i++;
                continue;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                out.write(0xFF);
                out.write(marker);
                i += 2;
                continue;
            }
            if (i + 3 >= in.length) {
                break;
            }
            int length = ((in[i + 2] & 0xFF) << 8) | (in[i + 3] & 0xFF);
            int end = i + 2 + length;
            if (length < 2 || end > in.length) {
                break;
            }
            boolean metadata = (marker >= 0xE1 && marker <= 0xEF) || marker == 0xFE;
            if (!metadata) {
                out.write(in, i, end - i);
            }
            i = end;
        }
        return out.toByteArray();
    }
}
