package com.xxsx.earth.engineering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class EngineeringV097RegressionTest {
    private static Path moduleRoot() {
        Path p = Path.of("").toAbsolutePath();
        return Files.exists(p.resolve("src/main/java")) ? p : p.resolve("neoforge-26.1.2");
    }

    @Test
    void turbineStatusClearsOutputFullImmediatelyWhenUnblocked() {
        assertEquals(EngineeringBlockEntities.STATUS_OUTPUT_FULL,
                EngineeringMath.resolveTurbineStatus(false, true, 900.0, 5000.0));
        assertEquals(EngineeringBlockEntities.STATUS_PRESSURIZED,
                EngineeringMath.resolveTurbineStatus(false, false, 900.0, 5000.0));
        assertEquals(EngineeringBlockEntities.STATUS_IDLE,
                EngineeringMath.resolveTurbineStatus(false, false, 0.0, 150.0));
        assertEquals(EngineeringBlockEntities.STATUS_NEED_STEAM,
                EngineeringMath.resolveTurbineStatus(false, false, 0.0, 50.0));
        assertEquals(EngineeringBlockEntities.STATUS_RUNNING,
                EngineeringMath.resolveTurbineStatus(true, true, 900.0, 5000.0));
    }

    @Test
    void guidePanelXStaysWithinViewportAtAllGuiScales() {
        assertEquals(200, EngineeringMath.computeGuidePanelX(344, 176, 864, 140));
        int narrowX = EngineeringMath.computeGuidePanelX(125, 176, 427, 140);
        assertTrue(narrowX >= 4, "Guide panel must not clip off left edge: " + narrowX);
        assertTrue(narrowX + 140 <= 427 - 4, "Guide panel must fit inside viewport: " + narrowX);
        assertEquals(240, EngineeringMath.computeGuidePanelX(60, 176, 420, 140));
    }

    @Test
    void fireboxThermodynamicsSweetSpotAndTurbineExcitationMath() {
        assertEquals(800, EngineeringMath.fireboxBurnTicks("minecraft:coal"));
        assertEquals(600, EngineeringMath.fireboxBurnTicks("minecraft:charcoal"));
        assertEquals(7200, EngineeringMath.fireboxBurnTicks("minecraft:coal_block"));
        assertEquals(0, EngineeringMath.fireboxBurnTicks("minecraft:stick"));
        assertEquals(0, EngineeringMath.fireboxBurnTicks(null));

        assertEquals(25.0, EngineeringMath.boilerEffectiveTemp(10.0, false));
        assertEquals(540.0, EngineeringMath.boilerEffectiveTemp(25.0, true));
        assertEquals(1350.0, EngineeringMath.boilerEffectiveTemp(1200.0, true));

        assertFalse(EngineeringMath.isBoilerHighPressureSweetSpot(11.9));
        assertTrue(EngineeringMath.isBoilerHighPressureSweetSpot(12.0));
        assertTrue(EngineeringMath.isBoilerHighPressureSweetSpot(17.4));
        assertFalse(EngineeringMath.isBoilerHighPressureSweetSpot(17.5));
        assertTrue(EngineeringMath.isBoilerOverpressured(17.5));

        double baseW = EngineeringMath.turbineGeneratedWatts(2.5, 500.0, false);
        double coilW = EngineeringMath.turbineGeneratedWatts(2.5, 500.0, true);
        assertEquals(0.0, EngineeringMath.turbineGeneratedWatts(0.2, 500.0, true));
        assertTrue(coilW > baseW * 1.34 && coilW < baseW * 1.36, "Copper coil excitation must boost output by 35%");

        assertEquals(4, EngineeringMath.crushingYieldForBase(4, true));
        assertEquals(3, EngineeringMath.crushingYieldForBase(4, false));
        assertEquals(2, EngineeringMath.crushingYieldForBase(2, false));
    }

    @Test
    void recipeCatalogSlotAcceptanceMatrixRejectsInvalidSlotsAndInputs() {
        assertTrue(EngineeringRecipeCatalog.acceptsSlot(MachineKind.STEAM_BOILER, 0, "minecraft:water_bucket"));
        assertTrue(EngineeringRecipeCatalog.acceptsSlot(MachineKind.STEAM_BOILER, 1, "minecraft:coal"));
        assertFalse(EngineeringRecipeCatalog.acceptsSlot(MachineKind.STEAM_BOILER, 1, "minecraft:water_bucket"));
        assertTrue(EngineeringRecipeCatalog.acceptsSlot(MachineKind.STEAM_TURBINE, 1, EngineeringRecipeCatalog.COPPER_COIL_ID));
        assertFalse(EngineeringRecipeCatalog.acceptsSlot(MachineKind.STEAM_TURBINE, 1, "minecraft:coal"));
        assertTrue(EngineeringRecipeCatalog.acceptsSlot(MachineKind.ORE_CRUSHER, 1, EngineeringRecipeCatalog.CAPACITOR_CELL_ID));
        assertTrue(EngineeringRecipeCatalog.acceptsSlot(MachineKind.ORE_CRUSHER, 1, EngineeringRecipeCatalog.ENGINEER_WRENCH_ID));
        assertFalse(EngineeringRecipeCatalog.acceptsSlot(MachineKind.ORE_CRUSHER, 2, "minecraft:raw_iron"));
        assertTrue(EngineeringRecipeCatalog.findMatch(MachineKind.ORE_CRUSHER, null).isEmpty());
        assertTrue(EngineeringRecipeCatalog.findMatch(MachineKind.ORE_CRUSHER, "").isEmpty());
    }

    @Test
    void blockEntitiesAndScreenCarryV097RegressionFixes() throws IOException {
        String be = Files.readString(
                moduleRoot().resolve("src/main/java/com/xxsx/earth/engineering/EngineeringBlockEntities.java"),
                StandardCharsets.UTF_8);
        assertFalse(be.contains("be.dataStatus != STATUS_OUTPUT_FULL"),
                "SteamTurbineBlockEntity must not latch STATUS_OUTPUT_FULL across ticks");
        assertTrue(be.contains("EngineeringMath.resolveTurbineStatus(charging, outputBlocked, be.rpm, be.storedWatts)"),
                "SteamTurbineBlockEntity must resolve status statelessly via EngineeringMath.resolveTurbineStatus");
        assertTrue(be.contains("be.dataStatus = STATUS_OUTPUT_FULL;\n                if (dirty) be.setChanged();")
                || be.contains("be.dataStatus = STATUS_OUTPUT_FULL;\r\n                if (dirty) be.setChanged();"),
                "OreCrusherBlockEntity must flush dirty EOU state before returning on STATUS_OUTPUT_FULL");

        String scr = Files.readString(
                moduleRoot().resolve("src/main/java/com/xxsx/earth/engineering/client/EngineeringMachineScreen.java"),
                StandardCharsets.UTF_8);
        assertTrue(scr.contains("EngineeringMath.computeGuidePanelX(this.leftPos, this.imageWidth, this.width, GUIDE_W)"),
                "EngineeringMachineScreen.guidePanelX() must clamp/flip within viewport");
    }
}
