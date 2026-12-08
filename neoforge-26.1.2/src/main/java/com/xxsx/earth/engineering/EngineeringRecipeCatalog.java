package com.xxsx.earth.engineering;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Single source of truth for all Earth: Engineering v0.4.0 machine processes & recipes.
 * Pure Java (zero Minecraft runtime dependency) powering runtime BlockEntities, JEI categories,
 * and JUnit 5 Stage 10 compliance gates.
 */
public final class EngineeringRecipeCatalog {
    public static final String CAPACITOR_CELL_ID = "earth_engineering:capacitor_cell";
    public static final String ENGINEER_WRENCH_ID = "earth_engineering:engineer_wrench";

    public enum MachineKind {
        STEAM_BOILER("earth_engineering:steam_boiler", "block.earth_engineering.steam_boiler", "jei.earth_engineering.category.steam_boiler", 20),
        STEAM_TURBINE("earth_engineering:steam_turbine", "block.earth_engineering.steam_turbine", "jei.earth_engineering.category.steam_turbine", 60),
        ORE_CRUSHER("earth_engineering:ore_crusher", "block.earth_engineering.ore_crusher", "jei.earth_engineering.category.ore_crusher", 70);

        private final String blockId;
        private final String titleKey;
        private final String jeiCategoryKey;
        private final int defaultTicks;

        MachineKind(String blockId, String titleKey, String jeiCategoryKey, int defaultTicks) {
            this.blockId = blockId;
            this.titleKey = titleKey;
            this.jeiCategoryKey = jeiCategoryKey;
            this.defaultTicks = defaultTicks;
        }

        public String blockId() { return blockId; }
        public String titleKey() { return titleKey; }
        public String jeiCategoryKey() { return jeiCategoryKey; }
        public int defaultTicks() { return defaultTicks; }

        public static MachineKind byOrdinal(int ordinal) {
            MachineKind[] values = values();
            if (ordinal < 0 || ordinal >= values.length) return STEAM_BOILER;
            return values[ordinal];
        }
    }

    public record EngineeringRecipe(
            String id,
            MachineKind kind,
            String inputId,
            int waterMbGain,
            boolean isOreYieldScaled,
            boolean isRechargeProcess,
            String out0Id,
            int out0Count,
            String out1Id,
            int out1Count,
            int processTicks,
            String loreNodeId,
            String noteKey
    ) {
        public boolean hasPrimaryOutput() {
            return out0Id != null && !out0Id.isEmpty() && out0Count > 0;
        }

        public boolean hasSecondaryOutput() {
            return out1Id != null && !out1Id.isEmpty() && out1Count > 0;
        }
    }

    private static final List<EngineeringRecipe> RECIPES = List.of(
            // === Industrial Steam Boiler: feedwater intake (+ heat >= 100C -> pressurized steam bar) ===
            new EngineeringRecipe(
                    "boiler_water_bucket", MachineKind.STEAM_BOILER,
                    "minecraft:water_bucket", 1000, false, false,
                    "minecraft:bucket", 1, "", 0, 20,
                    "earth_engineering:eng_steam_boiler", "jei.earth_engineering.note.boiler_water"),
            new EngineeringRecipe(
                    "boiler_ice", MachineKind.STEAM_BOILER,
                    "minecraft:ice", 1000, false, false,
                    "", 0, "", 0, 30,
                    "earth_engineering:eng_steam_boiler", "jei.earth_engineering.note.boiler_ice"),
            new EngineeringRecipe(
                    "boiler_snow_block", MachineKind.STEAM_BOILER,
                    "minecraft:snow_block", 500, false, false,
                    "", 0, "", 0, 25,
                    "earth_engineering:eng_steam_boiler", "jei.earth_engineering.note.boiler_snow"),

            // === Steam Turbine Dynamo: draws adjacent steam -> RPM + Watts -> recharges Capacitor Cell ===
            new EngineeringRecipe(
                    "turbine_recharge_capacitor", MachineKind.STEAM_TURBINE,
                    CAPACITOR_CELL_ID, 0, false, true,
                    CAPACITOR_CELL_ID, 1, "", 0, 60,
                    "earth_engineering:eng_capacitor_grid", "jei.earth_engineering.note.turbine_charge"),

            // === Mechanical Ore Crusher: powered 3x ore yield (or manual wrench 2x) + industrial pulverizing ===
            new EngineeringRecipe(
                    "crush_raw_iron", MachineKind.ORE_CRUSHER,
                    "minecraft:raw_iron", 0, true, false,
                    "earth_engineering:crushed_ore_pack", 3, "", 0, 70,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_ore"),
            new EngineeringRecipe(
                    "crush_raw_copper", MachineKind.ORE_CRUSHER,
                    "minecraft:raw_copper", 0, true, false,
                    "earth_engineering:crushed_copper_dust", 3, "", 0, 70,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_ore"),
            new EngineeringRecipe(
                    "crush_raw_gold", MachineKind.ORE_CRUSHER,
                    "minecraft:raw_gold", 0, true, false,
                    "earth_engineering:crushed_gold_dust", 3, "", 0, 70,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_ore"),
            new EngineeringRecipe(
                    "crush_cobblestone", MachineKind.ORE_CRUSHER,
                    "minecraft:cobblestone", 0, false, false,
                    "minecraft:gravel", 1, "minecraft:sand", 1, 50,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_stone"),
            new EngineeringRecipe(
                    "crush_deepslate", MachineKind.ORE_CRUSHER,
                    "minecraft:cobbled_deepslate", 0, false, false,
                    "minecraft:gravel", 2, "minecraft:flint", 1, 60,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_deepslate"),
            new EngineeringRecipe(
                    "crush_gravel", MachineKind.ORE_CRUSHER,
                    "minecraft:gravel", 0, false, false,
                    "minecraft:sand", 1, "minecraft:flint", 1, 45,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_gravel"),
            new EngineeringRecipe(
                    "crush_sandstone", MachineKind.ORE_CRUSHER,
                    "minecraft:sandstone", 0, false, false,
                    "minecraft:sand", 4, "", 0, 45,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_sandstone"),
            new EngineeringRecipe(
                    "crush_bone", MachineKind.ORE_CRUSHER,
                    "minecraft:bone", 0, false, false,
                    "minecraft:bone_meal", 5, "", 0, 40,
                    "earth_engineering:eng_ore_crushing", "jei.earth_engineering.note.crush_bone")
    );

    private EngineeringRecipeCatalog() {}

    public static List<EngineeringRecipe> all() {
        return RECIPES;
    }

    public static List<EngineeringRecipe> recipesFor(MachineKind kind) {
        return RECIPES.stream().filter(r -> r.kind() == kind).toList();
    }

    public static Optional<EngineeringRecipe> findMatch(MachineKind kind, String inputId) {
        if (inputId == null || inputId.isEmpty()) return Optional.empty();
        for (EngineeringRecipe r : RECIPES) {
            if (r.kind() == kind && r.inputId().equals(inputId)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    /**
     * Slot acceptance rules:
     * 0 = primary input (water/ice/snow for Boiler; capacitor cell for Turbine; ore/stone for Crusher)
     * 1 = auxiliary drive slot (Capacitor Cell or Engineer Wrench for Ore Crusher)
     */
    public static boolean acceptsSlot(MachineKind kind, int slot, String itemId) {
        if (itemId == null || itemId.isEmpty()) return false;
        if (slot == 0) {
            return RECIPES.stream().anyMatch(r -> r.kind() == kind && itemId.equals(r.inputId()));
        }
        if (slot == 1 && kind == MachineKind.ORE_CRUSHER) {
            return CAPACITOR_CELL_ID.equals(itemId) || ENGINEER_WRENCH_ID.equals(itemId);
        }
        return false;
    }

    /**
     * All newly synthesized mod-namespace outputs produced exclusively by engineering facilities
     * (excluding in-place tool recharging like Capacitor Cell recharge).
     */
    public static Set<String> allSynthesizedModOutputIds() {
        Set<String> out = new LinkedHashSet<>();
        for (EngineeringRecipe r : RECIPES) {
            if (r.isRechargeProcess()) continue;
            if (r.hasPrimaryOutput() && r.out0Id().startsWith("earth_engineering:")) out.add(r.out0Id());
            if (r.hasSecondaryOutput() && r.out1Id().startsWith("earth_engineering:")) out.add(r.out1Id());
        }
        return out;
    }

    public static Map<String, String> loreNodeByOutput() {
        Map<String, String> map = new LinkedHashMap<>();
        for (EngineeringRecipe r : RECIPES) {
            if (r.isRechargeProcess()) continue;
            if (r.hasPrimaryOutput() && r.out0Id().startsWith("earth_engineering:")) {
                map.putIfAbsent(r.out0Id(), r.loreNodeId());
            }
            if (r.hasSecondaryOutput() && r.out1Id().startsWith("earth_engineering:")) {
                map.putIfAbsent(r.out1Id(), r.loreNodeId());
            }
        }
        return map;
    }
}
