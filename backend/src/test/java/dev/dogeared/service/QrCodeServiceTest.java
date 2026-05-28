package dev.dogeared.service;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCodeServiceTest {

    private final QrCodeService service = new QrCodeService();

    @Test
    void rendersPngBytesAtRequestedSize() throws Exception {
        byte[] png = service.generatePng("https://example.com/pickup?t=abc", 320);
        assertNotNull(png);
        // First bytes of every PNG: 89 50 4E 47 0D 0A 1A 0A
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 0x50, png[1]);
        assertEquals((byte) 0x4E, png[2]);
        assertEquals((byte) 0x47, png[3]);

        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
        assertEquals(320, img.getWidth());
        assertEquals(320, img.getHeight());
    }

    @Test
    void clampsSizeBelowMinimum() throws Exception {
        byte[] png = service.generatePng("hi", 10);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(QrCodeService.MIN_SIZE, img.getWidth());
    }

    @Test
    void clampsSizeAboveMaximum() throws Exception {
        byte[] png = service.generatePng("hi", 5000);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(QrCodeService.MAX_SIZE, img.getWidth());
    }

    @Test
    void encodesUnicodeData() throws Exception {
        byte[] png = service.generatePng("https://example.com/pickup?t=ünïcødé", 200);
        assertTrue(png.length > 0);
    }
}
