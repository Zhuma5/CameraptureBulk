package dev.zhuma.camerapturebulk.gui;

import dev.zhuma.camerapturebulk.BulkConfig;
import dev.zhuma.camerapturebulk.BulkImportManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Settings screen. Reached from Mod Menu, from the "..." button on the import screen, or from
 * {@code /bulkimport config}. Changes apply immediately and are written to disk on every click.
 */
public class ConfigScreen extends Screen {
    private static final int W = 330;
    private static final int H = 262;
    private static final int ROW_H = 20;


    private final BulkImportManager manager = BulkImportManager.get();
    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();

    private int x0;
    private int y0;

    private record Row(String labelKey, Button button) {
    }

    public ConfigScreen(Screen parent) {
        super(Component.translatable("gui.camerapturebulk.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.rows.clear();
        this.x0 = (this.width - W) / 2;
        this.y0 = (this.height - H) / 2;

        int labelX = this.x0 + 12;
        int buttonX = this.x0 + W - 12 - 130;
        int first = this.y0 + 34;

        this.addRow(0, first, labelX, buttonX, "batch", this::batchLabel, this::cycleBatch);
        this.addRow(1, first, labelX, buttonX, "batchGap", this::batchGapLabel, this::cycleBatchGap);
        this.addRow(2, first, labelX, buttonX, "photoGap", this::photoGapLabel, this::cyclePhotoGap);
        this.addRow(3, first, labelX, buttonX, "full", this::fullLabel, this::cycleFull);
        this.addRow(4, first, labelX, buttonX, "requireCamera", this::requireCameraLabel, this::cycleRequireCamera);
        this.addRow(5, first, labelX, buttonX, "collisionGuard", this::collisionGuardLabel, this::cycleCollisionGuard);
        this.addRow(6, first, labelX, buttonX, "cameraTooltip", this::cameraTooltipLabel, this::cycleCameraTooltip);
        this.addRow(7, first, labelX, buttonX, "chatSummary", this::chatSummaryLabel, this::cycleChatSummary);
        this.addRow(8, first, labelX, buttonX, "validate", this::validateLabel, this::cycleValidate);

        int footer = this.y0 + H - 30;
        this.addRenderableWidget(Button.builder(Component.translatable("gui.camerapturebulk.config.reset"), b -> {
            this.manager.config().resetToDefaults();
            this.manager.config().save();
        }).bounds(this.x0 + 12, footer, 120, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.config.reset.tip")))
                .build());

        this.addRenderableWidget(Button.builder(Component.translatable("gui.camerapturebulk.config.done"), b -> this.onClose())
                .bounds(this.x0 + W - 112, footer, 100, 20).build());
    }

    private void addRow(int index, int first, int labelX, int buttonX, String key, Supplier<Component> label, Runnable action) {
        Button button = this.addRenderableWidget(Button.builder(label.get(), b -> {
            action.run();
            this.manager.config().save();
            this.refreshLabels();
        }).bounds(buttonX, first + index * ROW_H, 130, 18)
                .tooltip(Tooltip.create(Component.translatable("gui.camerapturebulk.config." + key + ".tip")))
                .build());
        this.rows.add(new Row("gui.camerapturebulk.config." + key, button));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.paintPanel(graphics);

        graphics.drawString(this.font, Component.translatable("gui.camerapturebulk.config.title"),
                this.x0 + 12, this.y0 + 10, Theme.TEXT, false);
        graphics.drawString(this.font, Component.translatable("gui.camerapturebulk.config.subtitle"),
                this.x0 + 12, this.y0 + 22, Theme.MUTED, false);

        for (int i = 0; i < this.rows.size(); i++) {
            Row row = this.rows.get(i);
            int y = this.y0 + 34 + i * ROW_H + 5;
            graphics.drawString(this.font, Component.translatable(row.labelKey()), this.x0 + 12, y, Theme.TEXT, false);
        }

        super.render(graphics, mouseX, mouseY, delta);
    }

    private void paintPanel(GuiGraphics graphics) {
        Theme.panel(graphics, this.x0, this.y0, W, H);
    }

    private void refreshLabels() {
        for (Row row : this.rows) {
            String key = row.labelKey().substring("gui.camerapturebulk.config.".length());
            row.button().setMessage(switch (key) {
                case "batch" -> this.batchLabel();
                case "batchGap" -> this.batchGapLabel();
                case "photoGap" -> this.photoGapLabel();
                case "full" -> this.fullLabel();
                case "requireCamera" -> this.requireCameraLabel();
                case "collisionGuard" -> this.collisionGuardLabel();
                case "cameraTooltip" -> this.cameraTooltipLabel();
                case "chatSummary" -> this.chatSummaryLabel();
                case "validate" -> this.validateLabel();
                default -> Component.empty();
            });
        }
    }

    // ------------------------------------------------------------------ labels

    private Component batchLabel() {
        return Component.translatable("gui.camerapturebulk.config.batch.value", this.manager.config().effectiveBatchSize());
    }

    private Component batchGapLabel() {
        return Component.translatable("gui.camerapturebulk.config.seconds",
                String.format("%.1f", this.manager.config().batchGapMillis / 1000.0));
    }

    private Component photoGapLabel() {
        return Component.translatable("gui.camerapturebulk.config.seconds",
                String.format("%.1f", this.manager.config().photoIntervalMillis / 1000.0));
    }

    private Component fullLabel() {
        return Component.translatable("gui.camerapturebulk.config.choice",
                this.manager.config().effectiveFullInventory() == BulkConfig.FullInventory.STOP
                        ? Component.translatable("gui.camerapturebulk.full.stop")
                        : Component.translatable("gui.camerapturebulk.full.drop"));
    }

    private Component requireCameraLabel() {
        return this.onOff(this.manager.config().requireCameraToOpen);
    }

    private Component collisionGuardLabel() {
        return this.onOff(this.manager.config().collisionGuard);
    }

    private Component cameraTooltipLabel() {
        return this.onOff(this.manager.config().showCameraTooltip);
    }

    private Component chatSummaryLabel() {
        return this.onOff(this.manager.config().chatSummary);
    }

    private Component validateLabel() {
        return this.onOff(this.manager.config().validateOnAdd);
    }

    private Component onOff(boolean value) {
        return Component.translatable(value
                ? "gui.camerapturebulk.config.on"
                : "gui.camerapturebulk.config.off");
    }

    // ------------------------------------------------------------------ cycles

    private void cycleBatch() {
        int[] values = {1, 5, 10, 20, 32};
        this.manager.config().setBatchSize(next(this.manager.config().effectiveBatchSize(), values));
    }

    private void cycleBatchGap() {
        int[] values = {2_000, 2_500, 3_000, 5_000, 10_000};
        this.manager.config().setBatchGapMillis(next(this.manager.config().batchGapMillis, values));
    }

    private void cyclePhotoGap() {
        int[] values = {100, 250, 500, 1_000};
        this.manager.config().photoIntervalMillis = next(this.manager.config().photoIntervalMillis, values);
    }

    private void cycleFull() {
        BulkConfig config = this.manager.config();
        config.fullInventory = config.effectiveFullInventory() == BulkConfig.FullInventory.STOP
                ? BulkConfig.FullInventory.DROP
                : BulkConfig.FullInventory.STOP;
    }

    private void cycleRequireCamera() {
        this.manager.config().requireCameraToOpen = !this.manager.config().requireCameraToOpen;
    }

    private void cycleCollisionGuard() {
        this.manager.config().collisionGuard = !this.manager.config().collisionGuard;
    }

    private void cycleCameraTooltip() {
        this.manager.config().showCameraTooltip = !this.manager.config().showCameraTooltip;
    }

    private void cycleChatSummary() {
        this.manager.config().chatSummary = !this.manager.config().chatSummary;
    }

    private void cycleValidate() {
        this.manager.config().validateOnAdd = !this.manager.config().validateOnAdd;
    }

    private static int next(int current, int[] values) {
        for (int value : values) {
            if (value > current) {
                return value;
            }
        }
        return values[0];
    }

    @Override
    protected void repositionElements() {
        this.rebuildWidgets();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }
}
