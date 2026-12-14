package dev.zhuma.camerapturebulk;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Drives the import one photo at a time and pauses between batches.
 *
 * <p>Things this class goes out of its way to guarantee:</p>
 * <ul>
 *     <li>exactly one upload is in flight at any moment (Camerapture's own uploader is reused),</li>
 *     <li>a hard pause between photos and an even longer pause between batches,</li>
 *     <li>nothing is sent while the game is paused or the player is dead/gone,</li>
 *     <li>stop is graceful: the photo already in the air is allowed to finish, and nothing is
 *     re-sent afterwards, so Start can pick up exactly where the run stopped.</li>
 * </ul>
 */
public final class BulkImportManager {
    private static final BulkImportManager INSTANCE = new BulkImportManager();

    /** Hard queue cap, so a stray folder drop cannot queue an unbounded amount of work. */
    public static final int MAX_FILES = 500;
    /** Single source files above this are refused; they would never fit the server's image limit anyway. */
    private static final long MAX_SOURCE_BYTES = 32L * 1024 * 1024;
    /** Total source size of the queue, to keep a 500-file drop from filling the disk by accident. */
    private static final long MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024;
    /** A batch also ends early once its source files add up to this, so volume is bounded too. */
    private static final long MAX_BATCH_BYTES = 8L * 1024 * 1024;
    /** A photo should be acknowledged within a few ticks. Ten seconds means something is wrong. */
    private static final int UPLOAD_TIMEOUT_TICKS = 200;
    /** If Camerapture somehow stays busy this long, the run gives up instead of hanging forever. */
    private static final int STALL_LIMIT_TICKS = 200;

    private final List<ImportFile> files = new ArrayList<>();

    private BulkConfig config = new BulkConfig();

    private boolean running;
    private boolean awaiting;
    private boolean cooling;
    private boolean stopping;
    private int waitTicks;
    private int batchCount;
    private int cooldown;
    private int photoCooldown;
    private long batchBytes;
    private int stalled;
    private int startedThisRun;
    private ImportFile current;

    private Component message = Component.empty();
    private boolean messageIsError;

    private BulkImportManager() {
    }

    public static BulkImportManager get() {
        return INSTANCE;
    }

    private static Component tr(String key) {
        return Component.translatable("msg.camerapturebulk." + key);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("msg.camerapturebulk." + key, args);
    }

    public void init(BulkConfig config) {
        this.config = config;
    }

    public BulkConfig config() {
        return this.config;
    }

    public List<ImportFile> files() {
        return Collections.unmodifiableList(this.files);
    }

    public boolean isRunning() {
        return this.running;
    }

    public boolean isCoolingDown() {
        return this.cooling;
    }

    public boolean isUploading() {
        return this.awaiting;
    }

    /** True after Stop was pressed while a photo was still in the air. */
    public boolean isStopping() {
        return this.stopping;
    }

    public ImportFile current() {
        return this.current;
    }

    public Component message() {
        return this.message;
    }

    public boolean messageIsError() {
        return this.messageIsError;
    }

    public int cooldownTicks() {
        return this.cooldown;
    }

    // ------------------------------------------------------------------ queue

    public void addPaths(Collection<Path> paths) {
        if (this.running || paths == null || paths.isEmpty()) {
            return;
        }

        int added = 0;
        int rejected = 0;
        int truncated = 0;
        int tooBig = 0;
        long total = this.totalBytes();

        for (Path raw : paths) {
            if (raw == null) {
                continue;
            }
            if (this.files.size() >= MAX_FILES) {
                truncated++;
                continue;
            }

            final Path absolute;
            try {
                absolute = raw.toAbsolutePath().normalize();
            } catch (Exception e) {
                rejected++;
                continue;
            }

            if (this.contains(absolute)) {
                continue;
            }

            try {
                if (!Files.isRegularFile(absolute)) {
                    rejected++;
                    continue;
                }
                long size = Files.size(absolute);
                if (size <= 0L) {
                    rejected++;
                    continue;
                }
                if (size > MAX_SOURCE_BYTES) {
                    ImportFile file = new ImportFile(absolute, size, ImportFile.Status.INVALID);
                    file.setNote("larger than 32 MB");
                    this.files.add(file);
                    added++;
                    continue;
                }
                if (total + size > MAX_TOTAL_BYTES) {
                    tooBig++;
                    continue;
                }
                total += size;

                if (this.config.validateOnAdd) {
                    ImportFile file = new ImportFile(absolute, size, ImportFile.Status.VALIDATING);
                    this.files.add(file);
                    ImportValidator.validate(file);
                } else {
                    this.files.add(new ImportFile(absolute, size, ImportFile.Status.READY));
                }
                added++;
            } catch (Exception e) {
                rejected++;
            }
        }

        if (added > 0) {
            this.messageIsError = false;
            this.message = added == 1 ? tr("added.one") : tr("added.many", added);
        }
        if (truncated > 0) {
            this.messageIsError = true;
            this.message = tr("queue.limit", MAX_FILES, truncated);
        } else if (tooBig > 0) {
            this.messageIsError = true;
            this.message = tr("queue.bytes", tooBig);
        } else if (added == 0 && rejected > 0) {
            this.messageIsError = true;
            this.message = tr("unreadable");
        }
    }

    private boolean contains(Path path) {
        for (ImportFile file : this.files) {
            if (file.path().equals(path)) {
                return true;
            }
        }
        return false;
    }

    private long totalBytes() {
        long total = 0L;
        for (ImportFile file : this.files) {
            total += file.sizeBytes();
        }
        return total;
    }

    public void clear() {
        if (this.running) {
            return;
        }
        this.files.clear();
        this.startedThisRun = 0;
        this.batchCount = 0;
        this.batchBytes = 0L;
        this.message = Component.empty();
        this.messageIsError = false;
    }

    // ------------------------------------------------------------------ control

    public boolean start() {
        if (this.running) {
            return false;
        }

        if (!CameraptureBridge.isAvailable()) {
            this.setMessage(tr("no.camerapture", CameraptureBridge.problem()), true);
            return false;
        }

        Player player = Minecraft.getInstance().player;
        if (player == null) {
            this.setMessage(tr("no.world"), true);
            return false;
        }

        Component retried = null;
        if (this.count(ImportFile.Status.READY) == 0) {
            int failed = this.count(ImportFile.Status.FAILED);
            if (failed > 0) {
                for (ImportFile file : this.files) {
                    if (file.status() == ImportFile.Status.FAILED) {
                        file.setStatus(ImportFile.Status.READY);
                        file.setNote("");
                    }
                }
                retried = tr("retrying", failed);
            }
        }

        if (this.count(ImportFile.Status.READY) == 0) {
            this.setMessage(tr("nothing"), true);
            return false;
        }

        if (!CameraptureBridge.holdsCamera(player)) {
            this.setMessage(tr("hold.camera"), true);
            return false;
        }

        if (!CameraptureBridge.isCreative(player) && CameraptureBridge.paperCount(player) <= 0) {
            this.setMessage(tr("no.paper"), true);
            return false;
        }

        if (this.config.effectiveFullInventory() == BulkConfig.FullInventory.STOP
                && !CameraptureBridge.hasRoomForAPicture(player)) {
            this.setMessage(tr("inventory.full"), true);
            return false;
        }

        this.running = true;
        this.awaiting = false;
        this.cooling = false;
        this.stopping = false;
        this.waitTicks = 0;
        this.batchCount = 0;
        this.batchBytes = 0L;
        this.cooldown = 0;
        this.photoCooldown = 0;
        this.stalled = 0;
        this.startedThisRun = 0;
        this.current = null;
        this.setMessage(retried != null ? retried : tr("started"), false);
        return true;
    }

    /** User pressed Stop: let the photo in the air finish, then stop. */
    public void requestStop() {
        if (!this.running) {
            return;
        }
        if (this.awaiting) {
            this.stopping = true;
            this.setMessage(tr("stopping"), false);
            return;
        }
        this.stopWithSummary();
    }

    /** Immediate stop, used for errors and for leaving the world. */
    public void stop(Component reason, boolean error) {
        if (this.current != null) {
            this.current.setStatus(ImportFile.Status.FAILED);
            if (this.current.note().isEmpty()) {
                this.current.setNote("interrupted");
            }
            this.current = null;
        }
        this.running = false;
        this.awaiting = false;
        this.cooling = false;
        this.stopping = false;
        this.cooldown = 0;
        this.photoCooldown = 0;
        this.batchBytes = 0L;
        this.stalled = 0;
        if (reason != null) {
            this.setMessage(reason, error);
        }
    }

    /** Called when the player disconnects; keeps the queue so it can be resumed later. */
    public void onDisconnect() {
        if (this.running) {
            this.stop(tr("left.world"), true);
        }
    }

    private void stopWithSummary() {
        int done = this.count(ImportFile.Status.DONE);
        Component reason = done == 0 ? tr("stopped.none") : tr("stopped", done);
        this.stop(reason, false);
        this.announce(reason);
    }

    /** Chat line, so the player notices the end of a run they started and then walked away from. */
    private void announce(Component text) {
        if (!this.config.chatSummary) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.translatable("chat.camerapturebulk.prefix").copy().append(text), false);
        }
    }

    private void setMessage(Component message, boolean error) {
        this.message = message == null ? Component.empty() : message;
        this.messageIsError = error;
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        if (!this.running) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused()) {
            // Singleplayer pause: do not pile packets up in the connection buffer.
            return;
        }

        Player player = minecraft.player;
        if (player == null) {
            this.stop(tr("left.world"), true);
            return;
        }
        if (player.isDeadOrDying()) {
            this.stop(tr("died"), true);
            return;
        }
        if (player.isRemoved()) {
            this.stop(tr("removed"), true);
            return;
        }

        if (this.awaiting) {
            this.waitTicks++;

            if (!CameraptureBridge.isBusy()) {
                this.awaiting = false;
                this.waitTicks = 0;
                this.stalled = 0;
                this.photoCooldown = this.config.effectivePhotoIntervalTicks();
                if (this.current != null) {
                    this.current.setStatus(ImportFile.Status.DONE);
                    this.current = null;
                }
                if (this.stopping) {
                    this.stopWithSummary();
                }
                return;
            }

            if (this.waitTicks > UPLOAD_TIMEOUT_TICKS) {
                this.awaiting = false;
                this.waitTicks = 0;
                this.photoCooldown = this.config.effectivePhotoIntervalTicks();
                if (this.current != null) {
                    this.current.setStatus(ImportFile.Status.FAILED);
                    this.current.setNote("no answer");
                    this.current = null;
                }
                if (this.stopping) {
                    this.stopWithSummary();
                }
                return;
            }
            return;
        }

        if (this.stopping) {
            this.stopWithSummary();
            return;
        }

        if (this.photoCooldown > 0) {
            this.photoCooldown--;
            return;
        }

        if (this.cooling) {
            this.cooldown--;
            if (this.cooldown <= 0) {
                this.cooling = false;
                this.cooldown = 0;
                this.batchCount = 0;
                this.batchBytes = 0L;
            }
            return;
        }

        ImportFile next = this.nextQueued();
        if (next == null) {
            if (this.count(ImportFile.Status.VALIDATING) > 0) {
                // Files are still being inspected on the validator thread; wait for them.
                return;
            }
            this.finish();
            return;
        }

        if (!this.preflight(player)) {
            return;
        }

        boolean batchFull = this.batchCount >= this.config.effectiveBatchSize();
        boolean batchHeavy = this.batchCount > 0 && this.batchBytes + next.sizeBytes() > MAX_BATCH_BYTES;
        if (batchFull || batchHeavy) {
            this.cooling = true;
            this.cooldown = Math.max(1, this.config.effectiveGapTicks());
            this.setMessage(tr("batch"), false);
            return;
        }

        if (CameraptureBridge.isBusy()) {
            // Camerapture is still holding a picture from an earlier timeout. Never overwrite it.
            this.stalled++;
            if (this.stalled > STALL_LIMIT_TICKS) {
                this.stop(tr("stalled"), true);
            }
            return;
        }
        this.stalled = 0;

        this.startFile(next);
    }

    private boolean preflight(Player player) {
        if (!CameraptureBridge.holdsCamera(player)) {
            this.stop(tr("camera.gone"), true);
            return false;
        }
        if (!CameraptureBridge.isCreative(player) && CameraptureBridge.paperCount(player) <= 0) {
            this.stop(tr("paper.out"), true);
            return false;
        }
        if (this.config.effectiveFullInventory() == BulkConfig.FullInventory.STOP
                && !CameraptureBridge.hasRoomForAPicture(player)) {
            this.stop(tr("inventory.full.stop"), true);
            return false;
        }
        return true;
    }

    private void startFile(ImportFile file) {
        this.current = file;
        file.setStatus(ImportFile.Status.UPLOADING);
        this.batchCount++;
        this.batchBytes += file.sizeBytes();
        this.startedThisRun++;

        if (!CameraptureBridge.upload(file.path())) {
            file.setStatus(ImportFile.Status.FAILED);
            if (file.note().isEmpty()) {
                file.setNote("could not read it");
            }
            this.current = null;
            this.photoCooldown = this.config.effectivePhotoIntervalTicks();
            return;
        }

        // Camerapture sets its picture field before sending, so this means the file was readable.
        if (!CameraptureBridge.isBusy()) {
            file.setStatus(ImportFile.Status.FAILED);
            file.setNote("could not read it");
            this.current = null;
            this.photoCooldown = this.config.effectivePhotoIntervalTicks();
            return;
        }

        this.awaiting = true;
        this.waitTicks = 0;
    }

    private ImportFile nextQueued() {
        for (ImportFile file : this.files) {
            if (file.status() == ImportFile.Status.READY) {
                return file;
            }
        }
        return null;
    }

    private void finish() {
        int done = this.count(ImportFile.Status.DONE);
        int skipped = this.count(ImportFile.Status.FAILED) + this.count(ImportFile.Status.INVALID);
        this.running = false;
        this.awaiting = false;
        this.cooling = false;
        this.stopping = false;
        this.current = null;
        this.photoCooldown = 0;
        Component summary = skipped > 0 ? tr("finished.skipped", done, skipped) : tr("finished", done);
        this.setMessage(summary, skipped > 0 && done == 0);
        this.announce(summary);
    }

    // ------------------------------------------------------------------ stats

    public int count(ImportFile.Status status) {
        int total = 0;
        for (ImportFile file : this.files) {
            if (file.status() == status) {
                total++;
            }
        }
        return total;
    }

    public int pendingCount() {
        return this.count(ImportFile.Status.READY)
                + this.count(ImportFile.Status.VALIDATING)
                + this.count(ImportFile.Status.UPLOADING);
    }

    public int finishedCount() {
        return this.count(ImportFile.Status.DONE)
                + this.count(ImportFile.Status.FAILED)
                + this.count(ImportFile.Status.INVALID);
    }

    public double progress() {
        if (this.files.isEmpty()) {
            return 0.0;
        }
        return this.finishedCount() / (double) this.files.size();
    }

    public int batchNumber() {
        int size = Math.max(1, this.config.effectiveBatchSize());
        if (this.startedThisRun == 0) {
            return 1;
        }
        return (this.startedThisRun - 1) / size + 1;
    }

    public int plannedBatches() {
        int size = Math.max(1, this.config.effectiveBatchSize());
        int remaining = this.startedThisRun + this.count(ImportFile.Status.READY) + this.count(ImportFile.Status.UPLOADING);
        return Math.max(1, (int) Math.ceil(remaining / (double) size));
    }
}
