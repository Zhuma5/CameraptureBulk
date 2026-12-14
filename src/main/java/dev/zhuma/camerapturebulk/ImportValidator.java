package dev.zhuma.camerapturebulk;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Checks files on a background thread before they are queued for upload.
 *
 * <p>It reads the image header first (cheap, catches unsupported or broken files and absurd
 * resolutions), then fully decodes normal-sized pictures. That decode is thrown away, but it warms
 * the OS file cache so the real upload later does not stall the render thread.</p>
 */
public final class ImportValidator {
    /** Anything above this is refused: decoding it could exhaust the client's heap. */
    private static final long MAX_PIXELS = 50_000_000L;
    /** Only warm the cache for sane sizes; a 40 MP decode is too much extra work per file. */
    private static final long WARM_DECODE_PIXELS = 25_000_000L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "camerapturebulk-validator");
        thread.setDaemon(true);
        return thread;
    });

    private ImportValidator() {
    }

    public static void validate(ImportFile file) {
        EXECUTOR.submit(() -> {
            try {
                inspect(file);
                file.setStatus(ImportFile.Status.READY);
            } catch (IOException e) {
                file.setNote(e.getMessage() == null ? "unreadable" : e.getMessage());
                file.setStatus(ImportFile.Status.INVALID);
            } catch (Throwable t) {
                file.setNote("unreadable");
                file.setStatus(ImportFile.Status.INVALID);
            }
        });
    }

    private static void inspect(ImportFile file) throws IOException {
        File handle = file.path().toFile();
        int width;
        int height;

        try (ImageInputStream stream = ImageIO.createImageInputStream(handle)) {
            if (stream == null) {
                throw new IOException("unsupported format");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IOException("unsupported format");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                width = reader.getWidth(0);
                height = reader.getHeight(0);
            } finally {
                reader.dispose();
            }
        }

        if (width < 1 || height < 1) {
            throw new IOException("empty image");
        }

        long pixels = (long) width * (long) height;
        if (pixels > MAX_PIXELS) {
            throw new IOException("too large (" + width + "x" + height + ")");
        }

        file.setDimensions(width, height);

        if (pixels <= WARM_DECODE_PIXELS) {
            BufferedImage decoded = ImageIO.read(handle);
            if (decoded == null) {
                throw new IOException("cannot decode");
            }
        }
    }
}
