package dev.zhuma.camerapturebulk.gui;

import dev.zhuma.camerapturebulk.CameraptureBulk;
import dev.zhuma.camerapturebulk.BulkConfig;
import dev.zhuma.camerapturebulk.BulkImportManager;
import dev.zhuma.camerapturebulk.CameraptureBridge;
import dev.zhuma.camerapturebulk.ImportFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The screen. Styled like a plain vanilla container: grey panel, sunken list, normal buttons.
 */
public class BulkImportScreen extends Screen {
    private static final int W = 352;
    private static final int H = 262;
    private static final int ROWS = 8;
    private static final int ROW_H = 15;

    private final BulkImportManager manager = BulkImportManager.get();

    private int x0;
    private int y0;
    private int page;

    private Button addButton;
    private Button startButton;
    private Button stopButton;
    private Button clearButton;
    private Button prevButton;
    private Button nextButton;
    private Button batchButton;
    private Button gapButton;
    private Button fullButton;
    private Button optionsButton;

    public BulkImportScreen() {
        super(Component.translatable("gui.camerapturebulk.title"));
    }

    @Override
    protected void init() {
        this.x0 = (this.width - W) / 2;
        this.y0 = (this.height - H) / 2;

        int buttons = this.y0 + 228;
        int chips = this.y0 + 6;

        this.addButton = this.addRenderableWidget(Button.builder(text("add"), b -> this.chooseFiles())
                .bounds(this.x0 + 10, buttons, 110, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.add.tip")))
                .build());
        this.startButton = this.addRenderableWidget(Button.builder(text("start"), b -> this.manager.start())
                .bounds(this.x0 + 124, buttons, 62, 20).build());
        this.stopButton = this.addRenderableWidget(Button.builder(text("stop"), b -> this.manager.requestStop())
                .bounds(this.x0 + 190, buttons, 54, 20).build());
        this.clearButton = this.addRenderableWidget(Button.builder(text("clear"), b -> {
            this.manager.clear();
            this.page = 0;
        }).bounds(this.x0 + 248, buttons, 54, 20).build());

        this.optionsButton = this.addRenderableWidget(Button.builder(text("options"), b -> this.openSettings())
                .bounds(this.x0 + 306, buttons, 22, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.options.tip")))
                .build());

        this.prevButton = this.addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            if (this.page > 0) {
                this.page--;
            }
        }).bounds(this.x0 + W - 58, this.y0 + 184, 22, 16).build());

        this.nextButton = this.addRenderableWidget(Button.builder(Component.literal(">"), b -> this.page++)
                .bounds(this.x0 + W - 32, this.y0 + 184, 22, 16).build());

        this.batchButton = this.addRenderableWidget(Button.builder(this.batchLabel(), b -> this.cycleBatch())
                .bounds(this.x0 + W - 232, chips, 74, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.batch.tip")))
                .build());

        this.gapButton = this.addRenderableWidget(Button.builder(this.gapLabel(), b -> this.cycleGap())
                .bounds(this.x0 + W - 152, chips, 68, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.gap.tip")))
                .build());

        this.fullButton = this.addRenderableWidget(Button.builder(this.fullLabel(), b -> this.cycleFull())
                .bounds(this.x0 + W - 78, chips, 68, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.full.tip")))
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.paintPanel(graphics);
        this.paintHeader(graphics);
        this.paintList(graphics);
        this.paintProgress(graphics);
        this.refreshButtons();

        super.render(graphics, mouseX, mouseY, delta);
    }

    // ------------------------------------------------------------------ panel

    private void paintPanel(GuiGraphics graphics) {
        Theme.panel(graphics, this.x0, this.y0, W, H);
    }

    private void paintHeader(GuiGraphics graphics) {
        graphics.drawString(this.font, label("title"), this.x0 + 10, this.y0 + 8, Theme.TEXT, false);
        graphics.drawString(this.font, label("subtitle"), this.x0 + 10, this.y0 + 20, Theme.MUTED, false);

        Player player = Minecraft.getInstance().player;
        String status;
        int colour;

        if (player == null) {
            status = label("noworld");
            colour = Theme.BAD;
        } else if (!CameraptureBridge.holdsCamera(player)) {
            status = label("need.camera");
            colour = Theme.BAD;
        } else if (!CameraptureBridge.isCreative(player) && CameraptureBridge.paperCount(player) <= 0) {
            status = label("need.paper");
            colour = Theme.BAD;
        } else if (CameraptureBridge.isCreative(player)) {
            status = label("creative");
            colour = Theme.MUTED;
        } else {
            int paper = CameraptureBridge.paperCount(player);
            status = Component.translatable("gui.camerapturebulk.ready", paper,
                    paper == 1 ? label("sheet") : label("sheets")).getString();
            colour = Theme.GOOD;
        }

        graphics.drawString(this.font, status, this.x0 + 10, this.y0 + 38, colour, false);

        int waiting = this.manager.pendingCount();
        String queued = Component.translatable("gui.camerapturebulk.waiting", waiting,
                waiting == 1 ? label("picture") : label("pictures")).getString();
        this.right(graphics, queued, this.x0 + W - 10, this.y0 + 38, Theme.MUTED);
    }

    // ------------------------------------------------------------------ list

    private void paintList(GuiGraphics graphics) {
        int left = this.x0 + 8;
        int top = this.y0 + 54;
        int width = W - 16;
        int height = 126;

        Theme.sunken(graphics, left, top, width, height);

        List<ImportFile> files = this.manager.files();
        int lastPage = files.isEmpty() ? 0 : (files.size() - 1) / ROWS;
        if (this.page > lastPage) {
            this.page = lastPage;
        }

        if (files.isEmpty()) {
            String hint = label("empty");
            graphics.drawString(this.font, hint, this.x0 + (W - this.font.width(hint)) / 2, this.y0 + 108, Theme.MUTED, false);
            return;
        }

        int start = this.page * ROWS;

        for (int row = 0; row < ROWS; row++) {
            int index = start + row;
            if (index >= files.size()) {
                break;
            }

            ImportFile file = files.get(index);
            int y = top + 4 + row * ROW_H;

            if (row % 2 == 0) {
                graphics.fill(left + 2, y - 2, left + width - 2, y + ROW_H - 3, Theme.ROW_TINT);
            }

            String mark;
            int markColour;
            switch (file.status()) {
                case VALIDATING -> {
                    mark = "...";
                    markColour = Theme.MUTED;
                }
                case READY -> {
                    mark = "-";
                    markColour = Theme.MUTED;
                }
                case INVALID, FAILED -> {
                    mark = "x";
                    markColour = Theme.BAD;
                }
                case UPLOADING -> {
                    mark = ">";
                    markColour = 0xFF1B4C8A;
                }
                default -> {
                    mark = "+";
                    markColour = Theme.GOOD;
                }
            }

            graphics.drawString(this.font, mark, left + 6, y, markColour, false);

            String name = this.fit(file.name(), W - 16 - 132 - 20);
            graphics.drawString(this.font, name, left + 20, y, file.status() == ImportFile.Status.INVALID ? Theme.BAD : Theme.TEXT, false);

            String dimensions = file.width() > 0 ? file.width() + "x" + file.height() : "";
            this.right(graphics, dimensions, this.x0 + W - 74, y, 0xFF4A4A4A);

            this.right(graphics, humanSize(file.sizeBytes()), this.x0 + W - 14, y, 0xFF4A4A4A);
        }

        String pageText = Component.translatable("gui.camerapturebulk.page", this.page + 1, lastPage + 1).getString();
        graphics.drawString(this.font, pageText, this.x0 + 12, this.y0 + 187, Theme.MUTED, false);

        int skipped = this.manager.count(ImportFile.Status.INVALID) + this.manager.count(ImportFile.Status.FAILED);
        String counts = Component.translatable("gui.camerapturebulk.counts",
                this.manager.count(ImportFile.Status.DONE), skipped).getString();
        this.right(graphics, counts, this.x0 + W - 66, this.y0 + 187, Theme.MUTED);
    }

    // ------------------------------------------------------------------ progress + status

    private void paintProgress(GuiGraphics graphics) {
        int left = this.x0 + 10;
        int top = this.y0 + 202;
        int width = W - 20;

        Theme.sunken(graphics, left, top, width, 6);

        int filled = (int) Math.round((width - 2) * this.manager.progress());
        if (filled > 0) {
            graphics.fill(left + 1, top + 1, left + 1 + filled, top + 5, Theme.BAR);
            graphics.hLine(left + 1, left + filled, top + 1, 0xFF6FBF6F);
        }

        String status;
        int colour;
        ImportFile current = this.manager.current();

        if (this.manager.isStopping()) {
            status = label("status.stopping");
            colour = Theme.WARN;
        } else if (this.manager.isUploading() && current != null) {
            status = Component.translatable("gui.camerapturebulk.sending", current.name()).getString();
            colour = Theme.TEXT;
        } else if (this.manager.isCoolingDown()) {
            status = Component.translatable("gui.camerapturebulk.nextbatch",
                    String.format("%.1f", this.manager.cooldownTicks() / 20.0)).getString();
            colour = Theme.WARN;
        } else if (!this.manager.message().getString().isEmpty()) {
            status = this.manager.message().getString();
            colour = this.manager.messageIsError() ? Theme.BAD : Theme.MUTED;
        } else {
            status = label("idle");
            colour = Theme.MUTED;
        }

        int statusRoom = this.manager.isRunning() ? W - 110 : W - 20;
        graphics.drawString(this.font, this.fit(status, statusRoom), this.x0 + 10, this.y0 + 211, colour, false);

        if (this.manager.isRunning()) {
            String batch = Component.translatable("gui.camerapturebulk.batchcounter",
                    this.manager.batchNumber(), this.manager.plannedBatches()).getString();
            this.right(graphics, batch, this.x0 + W - 10, this.y0 + 211, Theme.MUTED);
        }

        if (!CameraptureBridge.isAvailable()) {
            String problem = Component.translatable("gui.camerapturebulk.no.camerapture",
                    CameraptureBridge.problem()).getString();
            graphics.drawString(this.font, this.fit(problem, W - 20), this.x0 + 10, this.y0 + 251, Theme.BAD, false);
        } else {
            graphics.drawString(this.font, label("hint"), this.x0 + 10, this.y0 + 251, Theme.MUTED, false);
        }
    }

    private void refreshButtons() {
        boolean running = this.manager.isRunning();
        boolean available = CameraptureBridge.isAvailable();

        if (this.addButton != null) {
            this.addButton.active = !running && available;
        }
        if (this.startButton != null) {
            this.startButton.active = !running && available && this.manager.count(ImportFile.Status.READY) > 0;
        }
        if (this.stopButton != null) {
            this.stopButton.active = running;
        }
        if (this.clearButton != null) {
            this.clearButton.active = !running && !this.manager.files().isEmpty();
        }

        int lastPage = this.manager.files().isEmpty() ? 0 : (this.manager.files().size() - 1) / ROWS;
        if (this.prevButton != null) {
            this.prevButton.active = this.page > 0;
        }
        if (this.nextButton != null) {
            this.nextButton.active = this.page < lastPage;
        }
        if (this.batchButton != null) {
            this.batchButton.setMessage(this.batchLabel());
        }
        if (this.gapButton != null) {
            this.gapButton.setMessage(this.gapLabel());
        }
        if (this.fullButton != null) {
            this.fullButton.setMessage(this.fullLabel());
        }
    }

    // ------------------------------------------------------------------ helpers

    private Component batchLabel() {
        return Component.translatable("gui.camerapturebulk.batch", this.manager.config().effectiveBatchSize());
    }

    private Component gapLabel() {
        return Component.translatable("gui.camerapturebulk.gap",
                String.format("%.1f", this.manager.config().batchGapMillis / 1000.0));
    }

    private void cycleBatch() {
        int[] values = {5, 10, 20, 32};
        BulkConfig config = this.manager.config();
        int next = values[0];
        for (int value : values) {
            if (value > config.effectiveBatchSize()) {
                next = value;
                break;
            }
        }
        config.setBatchSize(next);
        config.save();
    }

    private Component fullLabel() {
        String mode = this.manager.config().effectiveFullInventory() == BulkConfig.FullInventory.STOP
                ? label("full.stop")
                : label("full.drop");
        return Component.translatable("gui.camerapturebulk.full", mode);
    }

    private void cycleFull() {
        BulkConfig config = this.manager.config();
        config.fullInventory = config.effectiveFullInventory() == BulkConfig.FullInventory.STOP
                ? BulkConfig.FullInventory.DROP
                : BulkConfig.FullInventory.STOP;
        config.save();
    }

    private void cycleGap() {
        int[] values = {2_000, 2_500, 3_000, 5_000, 10_000};
        BulkConfig config = this.manager.config();
        int next = values[0];
        for (int value : values) {
            if (value > config.batchGapMillis) {
                next = value;
                break;
            }
        }
        config.setBatchGapMillis(next);
        config.save();
    }

    private void right(GuiGraphics graphics, String text, int rightX, int y, int colour) {
        if (text == null || text.isEmpty()) {
            return;
        }
        graphics.drawString(this.font, text, rightX - this.font.width(text), y, colour, false);
    }

    private String fit(String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String dots = "...";
        int available = maxWidth - this.font.width(dots);
        if (available <= 0) {
            return dots;
        }
        int length = text.length();
        while (length > 0 && this.font.width(text.substring(0, length)) > available) {
            length--;
        }
        return text.substring(0, length) + dots;
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format("%.0f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /** Translated string, ready to be drawn with the default (non-shadow) text method. */
    private static String label(String key) {
        return Component.translatable("gui.camerapturebulk." + key).getString();
    }

    private static Component text(String key) {
        return Component.translatable("gui.camerapturebulk." + key);
    }

    // ------------------------------------------------------------------ input

    @Override
    protected void repositionElements() {
        this.rebuildWidgets();
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        this.manager.addPaths(paths);
        this.page = 0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        // The import keeps running; the keybind brings this screen back.
        this.minecraft.setScreen(null);
    }

    private void openSettings() {
        this.minecraft.setScreen(new ConfigScreen(this));
    }

    private void chooseFiles() {
        final Minecraft client = this.minecraft;
        Thread thread = new Thread(() -> {
            List<Path> picked = new ArrayList<>();
            try {
                MemoryStack stack = MemoryStack.stackPush();
                try {
                    PointerBuffer filters = stack.mallocPointer(1);
                    filters.put(stack.UTF8("*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp"));
                    filters.flip();
                    String result = TinyFileDialogs.tinyfd_openFileDialog(
                            "Pick some pictures", "", filters, "Pictures", true);
                    if (result != null) {
                        for (String piece : result.split("\\|")) {
                            if (!piece.isBlank()) {
                                try {
                                    picked.add(Path.of(piece.trim()));
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    }
                } finally {
                    stack.close();
                }
            } catch (Throwable t) {
                CameraptureBulk.LOG.warn("Could not open the file picker", t);
            }

            client.execute(() -> {
                if (picked.isEmpty()) {
                    return;
                }
                BulkImportManager.get().addPaths(picked);
                this.page = 0;
            });
        }, "camerapturebulk-files");
        thread.setDaemon(true);
        thread.start();
    }
}
