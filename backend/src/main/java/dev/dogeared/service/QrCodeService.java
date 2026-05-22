package dev.dogeared.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

@Service
public class QrCodeService {

    public static final int MIN_SIZE = 100;
    public static final int MAX_SIZE = 1000;
    public static final int DEFAULT_SIZE = 320;

    public byte[] generatePng(String data, int size) throws WriterException, IOException {
        int clamped = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));

        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        // Medium error correction balances scanability on glossy public-laptop
        // screens against a denser code; margin=1 keeps the code visible without
        // wasting half the requested pixel budget on whitespace.
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 1);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");

        QRCodeWriter writer = new QRCodeWriter();
        BitMatrix matrix = writer.encode(data, BarcodeFormat.QR_CODE, clamped, clamped, hints);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        }
    }
}
