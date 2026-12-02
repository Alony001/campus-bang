package com.campus.bang.upload;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 真实图片回归：不构造最小结构，而是拿真实文件 + JDK 自带编解码器验证。
 *
 * 构造样本只能证明「按我理解的格式能跑」，证明不了「真实编码器的输出不被弄坏」。
 * 这里做两件事：
 *   1. 真实浏览器截图（PNG，139KB，含多个辅助块）剥离后仍能被 ImageIO 解码，尺寸不变；
 *   2. 用 ImageIO 现编一张 JPEG，手工塞进 APP1(EXIF) 段，剥离后仍可解码、尺寸不变。
 */
class RealImageTest {

    private static byte[] resource(String name) throws Exception {
        try (InputStream in = RealImageTest.class.getResourceAsStream("/" + name)) {
            assertNotNull(in, "缺少测试资源 " + name);
            return in.readAllBytes();
        }
    }

    private static BufferedImage decode(byte[] bytes) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }

    @Test
    void realScreenshotSurvivesPngStrip() throws Exception {
        byte[] original = resource("sample-real.png");
        BufferedImage before = decode(original);
        assertNotNull(before, "样本本身应可解码");

        byte[] stripped = PngMetadataStripper.strip(original);

        BufferedImage after = decode(stripped);
        assertNotNull(after, "剥离后仍应可解码");
        assertEquals(before.getWidth(), after.getWidth());
        assertEquals(before.getHeight(), after.getHeight());
        assertTrue(stripped.length <= original.length);
        // PNG 签名完整
        assertEquals((byte) 0x89, stripped[0]);
        assertEquals('P', stripped[1]);
    }

    @Test
    void realJpegWithInjectedExifStillDecodes() throws Exception {
        byte[] png = resource("sample-real.png");
        BufferedImage image = decode(png);
        assertNotNull(image);

        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "jpg", jpegOut), "需要 JPEG 编码器");
        byte[] plain = jpegOut.toByteArray();

        // 在 SOI 之后插入一段 APP1(EXIF)，模拟手机照片
        byte[] payload = new byte[64];
        payload[0] = 'E';
        payload[1] = 'x';
        payload[2] = 'i';
        payload[3] = 'f';
        int segLen = payload.length + 2;
        ByteArrayOutputStream withExif = new ByteArrayOutputStream();
        withExif.write(0xFF);
        withExif.write(0xD8);
        withExif.write(0xFF);
        withExif.write(0xE1);
        withExif.write((segLen >> 8) & 0xFF);
        withExif.write(segLen & 0xFF);
        withExif.writeBytes(payload);
        withExif.write(plain, 2, plain.length - 2);
        byte[] tagged = withExif.toByteArray();

        byte[] stripped = ExifStripper.stripJpeg(tagged);

        BufferedImage after = decode(stripped);
        assertNotNull(after, "剥离后仍应可解码");
        assertEquals(image.getWidth(), after.getWidth());
        assertEquals(image.getHeight(), after.getHeight());
        assertTrue(stripped.length < tagged.length, "应比带 EXIF 的版本小");
        assertEquals(0xFF, stripped[0] & 0xFF);
        assertEquals(0xD8, stripped[1] & 0xFF);
    }
}
