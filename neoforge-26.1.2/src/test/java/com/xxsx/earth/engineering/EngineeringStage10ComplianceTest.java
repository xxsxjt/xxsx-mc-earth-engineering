package com.xxsx.earth.engineering;

import com.xxsx.earth.engineering.EngineeringRecipeCatalog.EngineeringRecipe;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Automated Gradle JUnit 5 compliance gate enforcing mc-dev-patterns.md §7.1–§7.3 for Earth: Engineering v0.6.0.
 */
class EngineeringStage10ComplianceTest {

    private static final Path MAIN_JAVA = Path.of("src/main/java/com/xxsx/earth/engineering");
    private static final Path RES = Path.of("src/main/resources");

    @Test
    void section7_1_allThreeIndustrialMachinesHaveRealMenuScreenAnd256GuiAtlas() throws Exception {
        String blocksSrc = Files.readString(MAIN_JAVA.resolve("EngineeringBlocks.java"));
        assertTrue(blocksSrc.contains("SteamBoilerBlock extends Block implements EntityBlock"));
        assertTrue(blocksSrc.contains("SteamTurbineBlock extends Block implements EntityBlock"));
        assertTrue(blocksSrc.contains("OreCrusherBlock extends Block implements EntityBlock"));
        assertTrue(blocksSrc.contains("sp.openMenu("), "All 3 industrial machines must open Vanilla+ GUI");

        String menuSrc = Files.readString(MAIN_JAVA.resolve("EngineeringMachineMenu.java"));
        String screenSrc = Files.readString(MAIN_JAVA.resolve("client/EngineeringMachineScreen.java"));
        assertTrue(menuSrc.contains("@IPNPlayerSideOnly"), "Menu must carry @IPNPlayerSideOnly");
        assertTrue(screenSrc.contains("@IPNPlayerSideOnly"), "Screen must carry @IPNPlayerSideOnly");
        assertFalse(Files.exists(Path.of("src/main/java/org/anti_ad")), "IPN stub must stay in compileOnly ipnApi sourceSet");

        Path guiPng = RES.resolve("assets/earth_engineering/textures/gui/engineering_machine_gui.png");
        assertTrue(Files.exists(guiPng), "256x256 Vanilla+ GUI atlas must exist");
        BufferedImage img = ImageIO.read(guiPng.toFile());
        assertNotNull(img);
        assertEquals(256, img.getWidth());
        assertEquals(256, img.getHeight());
    }

    @Test
    void section7_2_zeroCraftingOverlapZeroMaterialShortcutsAndZeroSoftlock() throws Exception {
        Set<String> facilityOutputs = EngineeringRecipeCatalog.allSynthesizedModOutputIds();
        assertEquals(3, facilityOutputs.size(), "All 3 crushed ore products must come exclusively from Ore Crusher");

        Path recipeDir = RES.resolve("data/earth_engineering/recipe");
        Pattern typePat = Pattern.compile("\"type\"\\s*:\\s*\"([^\"]+)\"");
        Pattern resultIdPat = Pattern.compile("\"result\"\\s*:\\s*\\{[^}]*\"id\"\\s*:\\s*\"([^\"]+)\"");

        Set<String> craftingTableOutputs = new HashSet<>();
        try (var stream = Files.list(recipeDir)) {
            for (Path recipeFile : stream.filter(p -> p.toString().endsWith(".json")).toList()) {
                String json = Files.readString(recipeFile);
                String name = recipeFile.getFileName().toString();

                assertFalse(json.contains("minecraft:redstone"), "Forbidden redstone shortcut in " + name);
                assertFalse(json.contains("minecraft:glowstone"), "Forbidden glowstone shortcut in " + name);
                assertFalse(json.contains("minecraft:blaze_"), "Forbidden blaze shortcut in " + name);

                Matcher tm = typePat.matcher(json);
                if (tm.find() && tm.group(1).contains("crafting_")) {
                    Matcher rm = resultIdPat.matcher(json);
                    assertTrue(rm.find(), "Crafting recipe must declare result.id: " + name);
                    craftingTableOutputs.add(rm.group(1));
                }
            }
        }

        for (String out : facilityOutputs) {
            assertFalse(craftingTableOutputs.contains(out),
                    "§7.2 VIOLATION: facility output " + out + " is still craftable on 3x3 wooden table!");
        }

        // Zero-softlock starter verification
        assertTrue(craftingTableOutputs.contains("earth_engineering:steam_boiler"));
        assertTrue(craftingTableOutputs.contains("earth_engineering:steam_turbine"));
        assertTrue(craftingTableOutputs.contains("earth_engineering:ore_crusher"));
        assertTrue(craftingTableOutputs.contains("earth_engineering:engineer_wrench"));
        assertTrue(craftingTableOutputs.contains("earth_engineering:copper_coil"));
        assertTrue(craftingTableOutputs.contains("earth_engineering:capacitor_cell"));

        // Starter boiler intake and ore crushing work from 100% vanilla inputs
        assertTrue(EngineeringRecipeCatalog.findMatch(MachineKind.STEAM_BOILER, "minecraft:water_bucket").isPresent());
        assertTrue(EngineeringRecipeCatalog.findMatch(MachineKind.ORE_CRUSHER, "minecraft:raw_iron").isPresent());
    }

    @Test
    void section7_3_threeSyncCodeJeiLoreAndNoDuplicateLangNames() throws Exception {
        String jeiPlugin = Files.readString(MAIN_JAVA.resolve("integration/jei/EngineeringJeiPlugin.java"));
        assertTrue(jeiPlugin.contains("@JeiPlugin"));
        assertTrue(jeiPlugin.contains("EngineeringRecipeCatalog.recipesFor(kind)"));
        assertTrue(jeiPlugin.contains("BOILER_TYPE"));
        assertTrue(jeiPlugin.contains("TURBINE_TYPE"));
        assertTrue(jeiPlugin.contains("CRUSHER_TYPE"));

        for (MachineKind kind : MachineKind.values()) {
            assertFalse(EngineeringRecipeCatalog.recipesFor(kind).isEmpty(), "Missing catalog entries for " + kind);
        }

        String zhCn = Files.readString(RES.resolve("assets/earth_engineering/lang/zh_cn.json"));
        String enUs = Files.readString(RES.resolve("assets/earth_engineering/lang/en_us.json"));
        Map<String, String> loreByOutput = EngineeringRecipeCatalog.loreNodeByOutput();
        assertEquals(EngineeringRecipeCatalog.allSynthesizedModOutputIds(), loreByOutput.keySet());

        for (var entry : loreByOutput.entrySet()) {
            String itemId = entry.getKey();
            String shortId = itemId.substring(itemId.indexOf(":") + 1);
            String nodeShort = entry.getValue().substring(entry.getValue().indexOf(":") + 1);
            Path nodeJson = RES.resolve("data/earth_engineering/earth_lore/knowledge_node/" + nodeShort + ".json");
            assertTrue(Files.exists(nodeJson), "Missing lore node JSON: " + nodeJson);

            String loreKey = "\"lore.earth_engineering." + nodeShort + "\"";
            assertTrue(zhCn.contains(loreKey), "Missing zh_cn lore key " + loreKey);
            assertTrue(enUs.contains(loreKey), "Missing en_us lore key " + loreKey);
            assertTrue(zhCn.contains(shortId), "zh_cn lore must document output " + shortId);
            assertTrue(enUs.contains(shortId), "en_us lore must document output " + shortId);
        }

        for (EngineeringRecipe recipe : EngineeringRecipeCatalog.all()) {
            assertTrue(zhCn.contains("\"" + recipe.noteKey() + "\""), "Missing zh_cn noteKey: " + recipe.noteKey());
            assertTrue(enUs.contains("\"" + recipe.noteKey() + "\""), "Missing en_us noteKey: " + recipe.noteKey());
        }

        assertNoDuplicateDisplayNames(zhCn, "zh_cn.json");
        assertNoDuplicateDisplayNames(enUs, "en_us.json");

        assertEquals("0.6.1", EarthEngineering.VERSION);
        assertTrue(Files.readString(RES.resolve("META-INF/neoforge.mods.toml")).contains("version = \"0.6.1\""));
    }

    private static void assertNoDuplicateDisplayNames(String langJson, String filename) {
        Pattern entryPat = Pattern.compile("\"((?:item|block)\\.earth_engineering\\.[^\"]+)\"\\s*:\\s*\"([^\"]+)\"");
        Matcher m = entryPat.matcher(langJson);
        Map<String, String> seenValues = new HashMap<>();
        while (m.find()) {
            String key = m.group(1);
            String val = m.group(2);
            String prev = seenValues.putIfAbsent(val, key);
            assertNull(prev, "[LANG-DUP-NAME] Duplicate display name [" + val + "] in " + filename + " for " + prev + " and " + key);
        }
    }

    @Test
    void allBlockModelsAreSculpted3D() throws Exception {
        Path modelDir = RES.resolve("assets/earth_engineering/models/block");
        try (var stream = Files.list(modelDir)) {
            var files = stream.filter(p -> p.toString().endsWith(".json")).toList();
            assertFalse(files.isEmpty());
            for (Path f : files) {
                String json = Files.readString(f);
                assertFalse(json.contains("minecraft:block/cube_all"), "Flat cube_all forbidden: " + f.getFileName());
                assertTrue(json.contains("\"elements\""), "Block model must define 3D elements: " + f.getFileName());
            }
        }
    }
}
