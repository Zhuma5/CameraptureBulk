package dev.zhuma.camerapturebulk;

import java.nio.file.Path;

/**
 * One queued image. Every mutable field is written from the validator thread or the client
 * thread and read from the render thread, hence volatile.
 */
public final class ImportFile {

    public enum Status {
        /** Header is being read on a worker thread. */
        VALIDATING,
        /** Ready to be handed to Camerapture. */
        READY,
        /** Not a readable image, too large, or otherwise unusable. */
        INVALID,
        /** New picture packet sent, waiting for the server's upload request. */
        UPLOADING,
        /** Handed over to the server. */
        DONE,
        /** Upload was started but did not complete. */
        FAILED
    }

    private final Path path;
    private final String name;
    private final long sizeBytes;

    private volatile Status status;
    private volatile int width = -1;
    private volatile int height = -1;
    private volatile String note = "";

    ImportFile(Path path, long sizeBytes, Status status) {
        this.path = path;
        this.name = path.getFileName().toString();
        this.sizeBytes = sizeBytes;
        this.status = status;
    }

    public Path path() {
        return this.path;
    }

    public String name() {
        return this.name;
    }

    public long sizeBytes() {
        return this.sizeBytes;
    }

    public Status status() {
        return this.status;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    public String note() {
        return this.note;
    }

    void setStatus(Status status) {
        this.status = status;
    }

    void setDimensions(int width, int height) {
        this.width = width;
        this.height = height;
    }

    void setNote(String note) {
        this.note = note;
    }

}
