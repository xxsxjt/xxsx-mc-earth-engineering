package com.xxsx.earth.engineering.client;

import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlockEntities;
import com.xxsx.earth.engineering.EngineeringMachineMenu;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;

/**
 * Vanilla+ 256x256 industrial GUI screen for Steam Boiler, Steam Turbine, and Ore Crusher.
 * Displays animated progress bar, live Rankine pressure / Watts / power-mode gauge,
 * empty-slot silhouettes, live status text, and contextual hover tooltips.
 */
@IPNPlayerSideOnly
public final class EngineeringMachineScreen extends AbstractContainerScreen<EngineeringMachineMenu> {
    private static final Identifier GUI_TEX = EarthEngineering.id("textures/gui/engineering_machine_gui.png");
    private static final int ATLAS_SIZE = 256;

    private static final int INK_TITLE = 0xFF2B2A28;
    private static final int INK_OK = 0xFF1F6E4A;
    private static final int INK_WARN = 0xFF9E3828;
    private static final int INK_MUTED = 0xFF565450;

    public EngineeringMachineScreen(EngineeringMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 73;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractBackground(g, mouseX, mouseY, delta);
        int x = this.leftPos;
        int y = this.topPos;

        // 1. Main 176x166 industrial panel
        g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x, y, 0.0F, 0.0F, this.imageWidth, this.imageHeight, ATLAS_SIZE, ATLAS_SIZE);

        // 2. Empty slot silhouettes
        if (!this.menu.getSlot(EngineeringBlockEntities.SLOT_PRIMARY).hasItem()) {
            float silU = switch (this.menu.kind()) {
                case STEAM_BOILER -> 176.0F;
                case STEAM_TURBINE -> 192.0F;
                case ORE_CRUSHER -> 208.0F;
            };
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 36, y + 28, silU, 32.0F, 16, 16, ATLAS_SIZE, ATLAS_SIZE);
        }
        if (!this.menu.getSlot(EngineeringBlockEntities.SLOT_AUX).hasItem()
                && this.menu.kind() == MachineKind.ORE_CRUSHER) {
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 36, y + 52, 192.0F, 32.0F, 16, 16, ATLAS_SIZE, ATLAS_SIZE);
        }

        // 3. Progress arrow at (68, 29) -> sprite (176, 0, 32, 16)
        int progress = this.menu.progress();
        int maxProgress = this.menu.maxProgress();
        if (progress > 0 && maxProgress > 0) {
            int arrowW = Math.max(1, Math.min(32, (32 * progress) / maxProgress));
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 68, y + 29, 176.0F, 0.0F, arrowW, 16, ATLAS_SIZE, ATLAS_SIZE);
        }

        // 4. Telemetry gauge bar at (68, 54) -> sprite (176, 20, 80, 8)
        int gaugeW = computeGaugeWidth();
        if (gaugeW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 68, y + 54, 176.0F, 20.0F, gaugeW, 8, ATLAS_SIZE, ATLAS_SIZE);
        }
    }

    private int computeGaugeWidth() {
        int val = this.menu.primaryGauge();
        return switch (this.menu.kind()) {
            case STEAM_BOILER -> Math.max(0, Math.min(80, (80 * val) / 180)); // 0..18.0 bar (tenths)
            case STEAM_TURBINE -> Math.max(0, Math.min(80, (80 * val) / 20000)); // 0..20,000 W
            case ORE_CRUSHER -> Math.max(0, Math.min(80, (80 * val) / 100)); // 0..100 power level
        };
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        String titleStr = this.title.getString();
        if (this.font.width(titleStr) > 160) {
            titleStr = this.font.plainSubstrByWidth(titleStr, 156) + "...";
        }
        g.text(this.font, titleStr, this.titleLabelX, this.titleLabelY, INK_TITLE, false);
        g.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, INK_TITLE, false);

        Component status = statusComponent();
        int color = switch (this.menu.statusCode()) {
            case EngineeringBlockEntities.STATUS_RUNNING,
                 EngineeringBlockEntities.STATUS_PRESSURIZED -> INK_OK;
            case EngineeringBlockEntities.STATUS_NEED_HEAT,
                 EngineeringBlockEntities.STATUS_NEED_WATER,
                 EngineeringBlockEntities.STATUS_NEED_STEAM,
                 EngineeringBlockEntities.STATUS_NEED_POWER,
                 EngineeringBlockEntities.STATUS_OUTPUT_FULL -> INK_WARN;
            default -> INK_MUTED;
        };
        String s = status.getString();
        if (this.font.width(s) > 100) {
            s = this.font.plainSubstrByWidth(s, 96) + "...";
        }
        g.text(this.font, s, 68, 65, color, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        drawTooltips(g, mouseX, mouseY);
    }

    private Component statusComponent() {
        return switch (this.menu.statusCode()) {
            case EngineeringBlockEntities.STATUS_PRESSURIZED -> {
                if (this.menu.kind() == MachineKind.STEAM_BOILER) {
                    yield Component.translatable("screen.earth_engineering.status.pressurized",
                            String.format("%.1f", this.menu.primaryGauge() / 10.0));
                }
                yield Component.translatable("screen.earth_engineering.status.turbine_spin", this.menu.secondaryGauge());
            }
            case EngineeringBlockEntities.STATUS_RUNNING -> {
                int pct = (this.menu.progress() * 100) / this.menu.maxProgress();
                yield Component.translatable("screen.earth_engineering.status.running", pct);
            }
            case EngineeringBlockEntities.STATUS_NEED_HEAT ->
                    Component.translatable("screen.earth_engineering.status.need_heat", this.menu.secondaryGauge());
            case EngineeringBlockEntities.STATUS_NEED_WATER ->
                    Component.translatable("screen.earth_engineering.status.need_water");
            case EngineeringBlockEntities.STATUS_NEED_STEAM ->
                    Component.translatable("screen.earth_engineering.status.need_steam");
            case EngineeringBlockEntities.STATUS_NEED_POWER ->
                    Component.translatable("screen.earth_engineering.status.need_power");
            case EngineeringBlockEntities.STATUS_OUTPUT_FULL ->
                    Component.translatable("screen.earth_engineering.status.output_full");
            default -> Component.translatable("screen.earth_engineering.status.idle");
        };
    }

    private void drawTooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (this.isHovering(67, 53, 82, 10, mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>();
            switch (this.menu.kind()) {
                case STEAM_BOILER -> {
                    lines.add(Component.translatable("screen.earth_engineering.meter.boiler_bar",
                            String.format("%.1f", this.menu.primaryGauge() / 10.0),
                            this.menu.auxFlag(),
                            this.menu.secondaryGauge()).withStyle(ChatFormatting.GOLD));
                    lines.add(Component.translatable("screen.earth_engineering.meter.boiler_hint").withStyle(ChatFormatting.GRAY));
                }
                case STEAM_TURBINE -> {
                    lines.add(Component.translatable("screen.earth_engineering.meter.turbine_watts",
                            this.menu.primaryGauge(), this.menu.secondaryGauge()).withStyle(ChatFormatting.AQUA));
                    lines.add(Component.translatable("screen.earth_engineering.meter.turbine_hint").withStyle(ChatFormatting.GRAY));
                }
                case ORE_CRUSHER -> {
                    int mode = this.menu.auxFlag();
                    String key = switch (mode) {
                        case 2 -> "screen.earth_engineering.meter.crusher_grid";
                        case 3 -> "screen.earth_engineering.meter.crusher_capacitor";
                        case 1 -> "screen.earth_engineering.meter.crusher_wrench";
                        default -> "screen.earth_engineering.meter.crusher_none";
                    };
                    lines.add(Component.translatable(key).withStyle(mode >= 2 ? ChatFormatting.GREEN : (mode == 1 ? ChatFormatting.YELLOW : ChatFormatting.RED)));
                    lines.add(Component.translatable("screen.earth_engineering.meter.crusher_hint").withStyle(ChatFormatting.GRAY));
                }
            }
            g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
        } else if (this.isHovering(67, 28, 34, 18, mouseX, mouseY)) {
            int pct = (this.menu.progress() * 100) / this.menu.maxProgress();
            g.setComponentTooltipForNextFrame(
                    this.font,
                    List.of(
                            Component.translatable("screen.earth_engineering.progress_tip", pct).withStyle(ChatFormatting.GOLD),
                            statusComponent().copy().withStyle(ChatFormatting.GRAY)
                    ),
                    mouseX, mouseY);
        }
    }
}
