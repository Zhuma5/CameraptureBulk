package dev.zhuma.camerapturebulk;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tiny JSON config. Deliberately dependency-free so the mod does not drag in a config library.
 */
public final class BulkConfig {
    /** Minimum pause between two batches. "2 or more seconds" is a hard floor. */
    public static final int MIN_BATCH_GAP_MS = 2_000;
    public static final int MAX_BATCH_GAP_MS = 15_000;
    /** Never send more than this many photos without a break, whatever the config says. */
    public static final int MAX_BATCH_SIZE = 32;
    public static final int MIN_BATCH_SIZE = 1;
    /** Hard floor between two photos, so a batch is never a burst. */
    public static final int MIN_PHOTO_INTERVAL_MS = 100;
    public static final int MAX_PHOTO_INTERVAL_MS = 2_000;

    /** What to do when the player's inventory cannot hold another picture. */
    public enum FullInventory {
        /** Stop the run and keep what is already in the inventory. */
        STOP,
        /** Keep going; the server drops the pictures on the floor. */
        DROP
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("camerapturebulk.json");

    /**
     * Photos uploaded in one batch before the mod pauses. Camerapture itself has no server-side
     * cooldown, so this value is the only thing protecting the server from a burst.
     */
    public int batchSize = 10;

    /** Pause between batches, in milliseconds. Clamped to [{@value #MIN_BATCH_GAP_MS}, {@value #MAX_BATCH_GAP_MS}]. */
    public int batchGapMillis = 2_500;

    /** Small pause after every single photo, so even a full batch drips out instead of bursting. */
    public int photoIntervalMillis = 250;

    /** Read image headers in the background when files are added, so unusable files are skipped early. */
    public boolean validateOnAdd = true;

    /** Stop or keep going when the inventory is full. */
    public FullInventory fullInventory = FullInventory.STOP;

    /** Only open the screen while a Camerapture camera is held. */
    public boolean requireCameraToOpen = false;

    /** Wait one tick before opening the screen and back off if another mod claimed it. */
    public boolean collisionGuard = true;

    /** Add a "Press N for bulk import" line to the camera's tooltip. */
    public boolean showCameraTooltip = true;

    /** Put a short summary in chat when a run finishes or is stopped. */
    public boolean chatSummary = true;

    public static BulkConfig load() {
        BulkConfig config = new BulkConfig();
        if (!Files.isRegularFile(FILE)) {
            config.save();
            return config;
        }
        try {
            String json = Files.readString(FILE, StandardCharsets.UTF_8);
            BulkConfig parsed = GSON.fromJson(json, BulkConfig.class);
            if (parsed != null) {
                config = parsed;
            }
        } catch (Exception e) {
            CameraptureBulk.LOG.warn("Could not read {}, using defaults", FILE, e);
        }
        config.normalize();
        return config;
    }

    public void save() {
        normalize();
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            CameraptureBulk.LOG.warn("Could not save {}", FILE, e);
        }
    }

    private void normalize() {
        this.batchSize = clamp(this.batchSize, MIN_BATCH_SIZE, MAX_BATCH_SIZE);
        this.batchGapMillis = clamp(this.batchGapMillis, MIN_BATCH_GAP_MS, MAX_BATCH_GAP_MS);
        this.photoIntervalMillis = clamp(this.photoIntervalMillis, MIN_PHOTO_INTERVAL_MS, MAX_PHOTO_INTERVAL_MS);
        if (this.fullInventory == null) {
            this.fullInventory = FullInventory.STOP;
        }
    }

    public void setBatchSize(int value) {
        this.batchSize = clamp(value, MIN_BATCH_SIZE, MAX_BATCH_SIZE);
    }

    public void setBatchGapMillis(int value) {
        this.batchGapMillis = clamp(value, MIN_BATCH_GAP_MS, MAX_BATCH_GAP_MS);
    }

    public int effectiveBatchSize() {
        return clamp(this.batchSize, MIN_BATCH_SIZE, MAX_BATCH_SIZE);
    }

    public int effectiveGapTicks() {
        return Math.max(1, (int) Math.round(clamp(this.batchGapMillis, MIN_BATCH_GAP_MS, MAX_BATCH_GAP_MS) / 50.0));
    }

    public int effectivePhotoIntervalTicks() {
        return Math.max(1, (int) Math.round(
                clamp(this.photoIntervalMillis, MIN_PHOTO_INTERVAL_MS, MAX_PHOTO_INTERVAL_MS) / 50.0));
    }

    public FullInventory effectiveFullInventory() {
        return this.fullInventory == null ? FullInventory.STOP : this.fullInventory;
    }

    public void copyFrom(BulkConfig other) {
        if (other == null) {
            return;
        }
        this.batchSize = other.batchSize;
        this.batchGapMillis = other.batchGapMillis;
        this.photoIntervalMillis = other.photoIntervalMillis;
        this.validateOnAdd = other.validateOnAdd;
        this.fullInventory = other.fullInventory;
        this.requireCameraToOpen = other.requireCameraToOpen;
        this.collisionGuard = other.collisionGuard;
        this.showCameraTooltip = other.showCameraTooltip;
        this.chatSummary = other.chatSummary;
        normalize();
    }

    public void resetToDefaults() {
        copyFrom(new BulkConfig());
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
