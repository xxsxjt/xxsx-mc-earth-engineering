package com.xxsx.earth.engineering.client;

import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlockEntities;
import com.xxsx.earth.engineering.EngineeringMachineMenu;
import com.xxsx.earth.engineering.EngineeringMath;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.EngineeringRecipe;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;

/**
 * Vanilla+ 256x256 industrial GUI screen for Steam Boiler, Steam Turbine, and Ore Crusher (v0.9.5).
 * Features:
 * - Visual 16x16 Item Icon Recipe Book ([?]) with < > pagination and native Minecraft item tooltips
 * - Interactive Steam Boiler [Vent] button when pressure >= 10.0 bar (surges adjacent turbines)
 * - Live Rankine Pressure / Water / Firebox / RPM / EOU Power Buffer gauges and contextual tooltips
 */
@IPNPlayerSideOnly
public final class EngineeringMachineScreen extends AbstractContainerScreen<EngineeringMachineMenu> {
    private static final Identifier GUI_TEX = EarthEngineering.id("textures/gui/engineering_machine_gui.png");
    private static final int ATLAS_SIZE = 256;
    private static final int RECIPES_PER_PAGE = 5;
    private static final int GUIDE_W = 130;

    private static final int INK_TITLE = 0xFF2B2A28;
    private static final int INK_OK = 0xFF1F6E4A;
    private static final int INK_WARN = 0xFF9E3828;
    private static final int INK_MUTED = 0xFF565450;

    private Button ventButton;
    private Button guideButton;
    private Button prevPageButton;
    private Button nextPageButton;
    private boolean showRecipeGuide = false;
    private int guidePage = 0;

    private ItemStack hoveredGuideStack = ItemStack.EMPTY;
    private EngineeringRecipe hoveredGuideRecipe = null;

    public EngineeringMachineScreen(EngineeringMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 73;
    }

    private int guidePanelX() {
        return EngineeringMath.computeGuidePanelX(this.leftPos, this.imageWidth, this.width, GUIDE_W);
    }

    private int totalGuidePages() {
        int count = EngineeringRecipeCatalog.recipesFor(this.menu.kind()).size();
        return Math.max(1, (count + RECIPES_PER_PAGE - 1) / RECIPES_PER_PAGE);
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.guideButton = this.addRenderableWidget(
                Button.builder(Component.literal("?"), btn -> {
                    this.showRecipeGuide = !this.showRecipeGuide;
                    updateButtonStates();
                }).bounds(x + 154, y + 3, 16, 16).build()
        );

        if (this.menu.kind() == MachineKind.STEAM_BOILER) {
            this.ventButton = this.addRenderableWidget(
                    Button.builder(Component.translatable("screen.earth_engineering.btn.vent"), btn ->
                            sendMenuButton(EngineeringMachineMenu.BTN_VENT))
                            .bounds(x + 114, y + 5, 36, 14).build()
            );
        }

        int gx = guidePanelX();
        this.prevPageButton = this.addRenderableWidget(
                Button.builder(Component.literal("<"), btn -> {
                    if (this.guidePage > 0) this.guidePage--;
                    updateButtonStates();
                }).bounds(gx + 6, y + 144, 18, 16).build()
        );
        this.nextPageButton = this.addRenderableWidget(
                Button.builder(Component.literal(">"), btn -> {
                    if (this.guidePage < totalGuidePages() - 1) this.guidePage++;
                    updateButtonStates();
                }).bounds(gx + GUIDE_W - 24, y + 144, 18, 16).build()
        );

        updateButtonStates();
    }

    private void sendMenuButton(int buttonId) {
        if (this.minecraft != null && this.minecraft.gameMode != null) {
            this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId);
        }
    }

    private void updateButtonStates() {
        if (this.ventButton != null) {
            this.ventButton.active = this.menu.primaryGauge() >= 100; // >= 10.0 bar
        }
        int pages = totalGuidePages();
        if (this.guidePage >= pages) this.guidePage = Math.max(0, pages - 1);
        if (this.prevPageButton != null) {
            this.prevPageButton.visible = this.showRecipeGuide;
            this.prevPageButton.active = this.showRecipeGuide && this.guidePage > 0;
        }
        if (this.nextPageButton != null) {
            this.nextPageButton.visible = this.showRecipeGuide;
            this.nextPageButton.active = this.showRecipeGuide && this.guidePage < pages - 1;
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        updateButtonStates();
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
        if (!this.menu.getSlot(EngineeringBlockEntities.SLOT_AUX).hasItem()) {
            float auxSilU = switch (this.menu.kind()) {
                case STEAM_BOILER -> 208.0F;
                case STEAM_TURBINE -> 192.0F;
                case ORE_CRUSHER -> 192.0F;
            };
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 36, y + 52, auxSilU, 32.0F, 16, 16, ATLAS_SIZE, ATLAS_SIZE);
        }

        // 3. Progress arrow at (68, 29) -> sprite (176, 0, 32, 16)
        int progress = this.menu.progress();
        int maxProgress = this.menu.maxProgress();
        if (progress > 0 && maxProgress > 0) {
            int arrowW = Math.max(1, Math.min(32, (32 * progress) / maxProgress));
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 68, y + 29, 176.0F, 0.0F, arrowW, 16, ATLAS_SIZE, ATLAS_SIZE);
        }

        // 4. Telemetry gauge bar at (68, 54, 80x8)
        int gaugeW = computeGaugeWidth();
        if (this.menu.kind() == MachineKind.STEAM_BOILER) {
            // Color-coded pressure zone bar (blue=low, green=sweet-spot 12-17.4 bar, red=overpressure >=17.5 bar)
            g.fill(x + 68, y + 54, x + 148, y + 62, 0xFF28282C);
            // Sweet-spot band marker (12.0..17.4 bar = pixels 53..77)
            g.fill(x + 68 + 53, y + 54, x + 68 + 77, y + 62, 0xFF1D4D2E);
            int barColor = switch (this.menu.extraB()) {
                case 3 -> 0xFFE84848;
                case 2 -> 0xFF3CD070;
                case 1 -> 0xFFE5A93B;
                default -> 0xFF569CD6;
            };
            if (gaugeW > 0) {
                g.fill(x + 68, y + 55, x + 68 + gaugeW, y + 61, barColor);
            }
            // Water thin strip underneath (80x2)
            int waterW = Math.max(0, Math.min(80, (80 * this.menu.auxFlag()) / EngineeringBlockEntities.MAX_BOILER_WATER_MB));
            g.fill(x + 68, y + 62, x + 148, y + 64, 0xFF1B2330);
            if (waterW > 0) {
                g.fill(x + 68, y + 62, x + 68 + waterW, y + 64, 0xFF3FA9F5);
            }
        } else if (gaugeW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, GUI_TEX, x + 68, y + 54, 176.0F, 20.0F, gaugeW, 8, ATLAS_SIZE, ATLAS_SIZE);
        }
    }

    private int computeGaugeWidth() {
        int val = this.menu.primaryGauge();
        return switch (this.menu.kind()) {
            case STEAM_BOILER -> Math.max(0, Math.min(80, (80 * val) / 180)); // 0..18.0 bar (tenths)
            case STEAM_TURBINE -> Math.max(0, Math.min(80, (80 * val) / 20000)); // 0..20,000 EOU
            case ORE_CRUSHER -> {
                if (this.menu.auxFlag() == 2) {
                    yield Math.max(4, Math.min(80, (80 * val) / (int) EngineeringBlockEntities.MAX_CRUSHER_EOU));
                }
                yield this.menu.auxFlag() == 3 ? 64 : (this.menu.auxFlag() == 1 ? 40 : 0);
            }
        };
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int maxTitleW = this.menu.kind() == MachineKind.STEAM_BOILER ? 102 : 140;
        String titleStr = this.title.getString();
        if (this.font.width(titleStr) > maxTitleW) {
            titleStr = this.font.plainSubstrByWidth(titleStr, maxTitleW - 6) + "...";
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
        g.text(this.font, s, 68, 66, color, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        this.hoveredGuideStack = ItemStack.EMPTY;
        this.hoveredGuideRecipe = null;
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (this.showRecipeGuide) {
            drawVisualRecipeBook(g, mouseX, mouseY);
        }
        drawTooltips(g, mouseX, mouseY);
    }

    private void drawVisualRecipeBook(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int gx = guidePanelX();
        int gy = this.topPos;
        int gh = 166;

        // Crisp dark industrial ledger frame
        g.fill(gx - 1, gy - 1, gx + GUIDE_W + 1, gy + gh + 1, 0xFF1A1B1F);
        g.fill(gx, gy, gx + GUIDE_W, gy + gh, 0xF0292B32);
        g.fill(gx, gy, gx + GUIDE_W, gy + 16, 0xFF393D47);

        String header = Component.translatable("screen.earth_engineering.guide.title").getString();
        if (this.font.width(header) > GUIDE_W - 10) {
            header = this.font.plainSubstrByWidth(header, GUIDE_W - 14) + "...";
        }
        g.text(this.font, header, gx + 5, gy + 4, 0xFFFFD885, false);

        List<EngineeringRecipe> list = EngineeringRecipeCatalog.recipesFor(this.menu.kind());
        int start = this.guidePage * RECIPES_PER_PAGE;
        int end = Math.min(list.size(), start + RECIPES_PER_PAGE);

        for (int i = start; i < end; i++) {
            EngineeringRecipe r = list.get(i);
            int row = i - start;
            int ry = gy + 21 + row * 24;
            boolean rowHover = mouseX >= gx + 4 && mouseX <= gx + GUIDE_W - 4 && mouseY >= ry && mouseY <= ry + 20;
            g.fill(gx + 4, ry, gx + GUIDE_W - 4, ry + 20, rowHover ? 0xFF424754 : 0xFF333742);
            if (rowHover) {
                this.hoveredGuideRecipe = r;
            }

            ItemStack in0 = EngineeringBlockEntities.stackForId(r.inputId(), 1);
            drawGuideIcon(g, in0, gx + 8, ry + 2, mouseX, mouseY);

            g.text(this.font, "->", gx + 32, ry + 6, 0xFFFFD98A, false);

            if (r.waterMbGain() > 0) {
                g.text(this.font, "+" + r.waterMbGain() + "mB", gx + 50, ry + 6, 0xFF66CCFF, false);
                if (r.hasPrimaryOutput()) {
                    drawGuideIcon(g, EngineeringBlockEntities.stackForId(r.out0Id(), r.out0Count()), gx + 104, ry + 2, mouseX, mouseY);
                }
            } else {
                if (r.hasPrimaryOutput()) {
                    drawGuideIcon(g, EngineeringBlockEntities.stackForId(r.out0Id(), r.out0Count()), gx + 52, ry + 2, mouseX, mouseY);
                }
                if (r.hasSecondaryOutput()) {
                    drawGuideIcon(g, EngineeringBlockEntities.stackForId(r.out1Id(), r.out1Count()), gx + 74, ry + 2, mouseX, mouseY);
                }
                if (r.isOreYieldScaled()) {
                    g.text(this.font, "3x", gx + 104, ry + 6, 0xFF6CE68A, false);
                }
            }
        }

        String pageLabel = (this.guidePage + 1) + "/" + totalGuidePages();
        int pw = this.font.width(pageLabel);
        g.text(this.font, pageLabel, gx + (GUIDE_W - pw) / 2, gy + 148, 0xFFD8D8DF, false);
    }

    private void drawGuideIcon(GuiGraphicsExtractor g, ItemStack stack, int ix, int iy, int mouseX, int mouseY) {
        if (stack.isEmpty()) return;
        g.fill(ix - 1, iy - 1, ix + 17, iy + 17, 0xFF20232A);
        g.item(stack, ix, iy);
        g.itemDecorations(this.font, stack, ix, iy);
        if (mouseX >= ix && mouseX < ix + 16 && mouseY >= iy && mouseY < iy + 16) {
            this.hoveredGuideStack = stack;
        }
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
        if (!this.hoveredGuideStack.isEmpty()) {
            g.setTooltipForNextFrame(this.font, this.hoveredGuideStack, mouseX, mouseY);
            return;
        }
        if (this.hoveredGuideRecipe != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(this.hoveredGuideRecipe.noteKey()).withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable("screen.earth_engineering.guide.time",
                    String.format("%.1fs", this.hoveredGuideRecipe.processTicks() / 20.0)).withStyle(ChatFormatting.GRAY));
            g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
            return;
        }

        if (this.isHovering(154, 3, 16, 16, mouseX, mouseY)) {
            g.setComponentTooltipForNextFrame(this.font,
                    List.of(Component.translatable("screen.earth_engineering.guide.toggle").withStyle(ChatFormatting.YELLOW)),
                    mouseX, mouseY);
            return;
        }
        if (this.menu.kind() == MachineKind.STEAM_BOILER && this.isHovering(114, 5, 36, 14, mouseX, mouseY)) {
            g.setComponentTooltipForNextFrame(this.font,
                    List.of(Component.translatable("screen.earth_engineering.btn.vent_tip").withStyle(ChatFormatting.AQUA)),
                    mouseX, mouseY);
            return;
        }

        if (this.isHovering(67, 53, 82, 12, mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>();
            switch (this.menu.kind()) {
                case STEAM_BOILER -> {
                    lines.add(Component.translatable("screen.earth_engineering.meter.boiler_bar",
                            String.format("%.1f", this.menu.primaryGauge() / 10.0),
                            this.menu.auxFlag(),
                            this.menu.secondaryGauge()).withStyle(ChatFormatting.GOLD));
                    if (this.menu.extraA() > 0) {
                        lines.add(Component.translatable("screen.earth_engineering.meter.boiler_firebox", this.menu.extraA())
                                .withStyle(ChatFormatting.YELLOW));
                    }
                    if (this.menu.extraB() == 2) {
                        lines.add(Component.translatable("screen.earth_engineering.meter.boiler_sweetspot").withStyle(ChatFormatting.GREEN));
                    } else if (this.menu.extraB() == 3) {
                        lines.add(Component.translatable("screen.earth_engineering.meter.boiler_overpressure").withStyle(ChatFormatting.RED));
                    }
                    lines.add(Component.translatable("screen.earth_engineering.meter.boiler_hint").withStyle(ChatFormatting.GRAY));
                }
                case STEAM_TURBINE -> {
                    lines.add(Component.translatable("screen.earth_engineering.meter.turbine_watts",
                            this.menu.primaryGauge(), this.menu.secondaryGauge()).withStyle(ChatFormatting.AQUA));
                    if (this.menu.auxFlag() > 0) {
                        lines.add(Component.translatable("screen.earth_engineering.meter.turbine_coil_active").withStyle(ChatFormatting.GREEN));
                    } else {
                        lines.add(Component.translatable("screen.earth_engineering.meter.turbine_coil_hint").withStyle(ChatFormatting.YELLOW));
                    }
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
                    lines.add(Component.translatable("screen.earth_engineering.meter.crusher_eou",
                            this.menu.primaryGauge(), EngineeringBlockEntities.MAX_CRUSHER_EOU).withStyle(ChatFormatting.AQUA));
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
