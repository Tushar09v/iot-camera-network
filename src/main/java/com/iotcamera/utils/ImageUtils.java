package com.iotcamera.utils;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Conversion helpers between BufferedImage and byte[] so the network layer
 * can stream frames without knowing anything about image formats.
 */
public final class ImageUtils {

    private ImageUtils() {
    }

    /**
     * Compress a BufferedImage into a JPEG byte array. JPEG is used instead
     * of PNG because it is dramatically smaller for photographic webcam
     * frames, which keeps the socket stream close to real time.
     */
    public static byte[] toByteArray(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(Constants.IMAGE_FORMAT);
        if (!writers.hasNext()) {
            // Fallback: no JPEG writer available, use default ImageIO write.
            ImageIO.write(image, Constants.IMAGE_FORMAT, baos);
            return baos.toByteArray();
        }

        ImageWriter writer = writers.next();
        try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(baos)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(Constants.JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }

    /** Reconstruct a BufferedImage from raw bytes received over the socket. */
    public static BufferedImage toBufferedImage(byte[] data) throws IOException {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(data)) {
            BufferedImage image = ImageIO.read(bais);
            if (image == null) {
                throw new IOException("Could not decode image bytes (corrupt frame or unsupported format).");
            }
            return image;
        }
    }
}
