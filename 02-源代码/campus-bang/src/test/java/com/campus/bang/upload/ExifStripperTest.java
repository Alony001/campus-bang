package com.campus.bang.upload;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ExifStripperTest {

    /** 造一段结构合法的最小 JPEG：SOI + APP1(EXIF) + APP0(JFIF) + SOS + 数据 + EOI */
    private static byte[] jpegWithExif() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        // APP1：EXIF 载荷（模拟 GPS 段）
        out.write(0xFF);
        out.write(0xE1);
        out.write(0x00);
        out.write(0x10);
        out.writeBytes(new byte[14]);
        // APP0：JFIF，必须保留
        out.write(0xFF);
        out.write(0xE0);
        out.write(0x00);
        out.write(0x10);
        out.writeBytes(new byte[14]);
        // SOS 之后是熵编码数据
        out.write(0xFF);
        out.write(0xDA);
        out.write(0x00);
        out.write(0x02);
        out.writeBytes(new byte[]{0x11, 0x22, 0x33});
        out.write(0xFF);
        out.write(0xD9);
        return out.toByteArray();
    }

    @Test
    void removesApp1ButKeepsJfifAndImageData() {
        byte[] in = jpegWithExif();
        byte[] out = ExifStripper.stripJpeg(in);

        assertTrue(out.length < in.length, "剥离后应更短");
        assertEquals(0xFF, out[0] & 0xFF);
        assertEquals(0xD8, out[1] & 0xFF);
        assertFalse(containsMarker(out, 0xE1), "APP1 应被移除");
        assertTrue(containsMarker(out, 0xE0), "JFIF(APP0) 应保留");
        // 图像数据与结束标记原样保留
        assertEquals(0xD9, out[out.length - 1] & 0xFF);
    }

    @Test
    void nonJpegIsReturnedUntouched() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
        assertArrayEquals(png, ExifStripper.stripJpeg(png));
        assertArrayEquals(new byte[0], ExifStripper.stripJpeg(new byte[0]));
    }

    private static boolean containsMarker(byte[] data, int marker) {
        for (int i = 0; i + 1 < data.length; i++) {
            if ((data[i] & 0xFF) == 0xFF && (data[i + 1] & 0xFF) == marker) {
                return true;
            }
        }
        return false;
    }
}
