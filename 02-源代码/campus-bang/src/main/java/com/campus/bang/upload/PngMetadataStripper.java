package com.campus.bang.upload;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * PNG 元数据剥离。
 *
 * PNG 的文本块（tEXt/zTXt/iTXt）、eXIf、tIME 都可能携带设备与位置信息。
 * 这些块与像素无关，删掉不影响显示。CRC 由块内数据决定，整块删除即可，
 * 其余块原样保留（不能改数据，否则 CRC 校验失败）。
 */
public final class PngMetadataStripper {

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private PngMetadataStripper() {
    }

    public static byte[] strip(byte[] in) {
        if (in == null || in.length < 8) {
            return in;
        }
        for (int i = 0; i < SIGNATURE.length; i++) {
            if (in[i] != SIGNATURE[i]) {
                return in;
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, 8);

        int i = 8;
        while (i + 8 <= in.length) {
            int length = ((in[i] & 0xFF) << 24) | ((in[i + 1] & 0xFF) << 16)
                    | ((in[i + 2] & 0xFF) << 8) | (in[i + 3] & 0xFF);
            if (length < 0 || i + 12 + length > in.length) {
                // 结构不完整：剩余字节原样保留，交给上传校验去拒
                out.write(in, i, in.length - i);
                return out.toByteArray();
            }
            String type = new String(in, i + 4, 4, StandardCharsets.US_ASCII);
            boolean metadata = switch (type) {
                case "tEXt", "zTXt", "iTXt", "eXIf", "tIME" -> true;
                default -> false;
            };
            if (!metadata) {
                out.write(in, i, 12 + length);
            }
            i += 12 + length;
            if ("IEND".equals(type)) {
                break;
            }
        }
        if (i < in.length) {
            out.write(in, i, in.length - i);
        }
        return out.toByteArray();
    }
}
