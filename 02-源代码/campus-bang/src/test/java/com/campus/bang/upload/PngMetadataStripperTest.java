package com.campus.bang.upload;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class PngMetadataStripperTest {

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
        int len = data.length;
        out.write((len >>> 24) & 0xFF);
        out.write((len >>> 16) & 0xFF);
        out.write((len >>> 8) & 0xFF);
        out.write(len & 0xFF);
        out.writeBytes(type.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(data);
        out.writeBytes(new byte[4]); // 测试里不校验 CRC
    }

    private static byte[] pngWithMetadata() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        chunk(out, "IHDR", new byte[13]);
        chunk(out, "tEXt", "Author\0someone".getBytes(StandardCharsets.ISO_8859_1));
        chunk(out, "eXIf", new byte[]{0x01, 0x02, 0x03});
        chunk(out, "IDAT", new byte[]{0x08, 0x09});
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    @Test
    void dropsTextAndExifChunksKeepsImageChunks() {
        byte[] in = pngWithMetadata();
        byte[] out = PngMetadataStripper.strip(in);
        String text = new String(out, StandardCharsets.ISO_8859_1);

        assertTrue(out.length < in.length);
        assertTrue(text.contains("IHDR"));
        assertTrue(text.contains("IDAT"));
        assertTrue(text.contains("IEND"));
        assertFalse(text.contains("tEXt"), "文本块应被移除");
        assertFalse(text.contains("eXIf"), "eXIf 块应被移除");
    }

    @Test
    void nonPngPassesThrough() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, 1, 2, 3};
        assertArrayEquals(jpeg, PngMetadataStripper.strip(jpeg));
    }
}
