package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class EngineeringMathAndIntegrityTest {

    @Test
    void rankineAndStructuralMathAreSound() {
        assertEquals(0.0, EngineeringMath.rankineEfficiency(95.0, 25.0));
        assertTrue(EngineeringMath.rankineEfficiency(450.0, 25.0) > 0.30);
        assertTrue(EngineeringMath.turbineRpm(12.0) > 500.0);
        assertTrue(EngineeringMath.electricalWatts(1200.0, 420.0) > 350.0);
        assertTrue(EngineeringMath.trussSafetyFactor(8, 4) > 2.0);
        assertEquals(3, EngineeringMath.crushingYield(true));
        assertEquals(2, EngineeringMath.crushingYield(false));
    }

    @Test
    void bridgeRegistersSteamEnergyLoadsAndGuild() {
        EngineeringEnergyBridge.registerAll();
        assertTrue(EarthCoreApi.energies().findType(EngineeringEnergyBridge.STEAM_ENTHALPY_ID).isPresent());
        assertTrue(EarthCoreApi.engineering().findKineticLoad("earth_engineering:steam_turbine").isPresent());
        assertTrue(EarthCoreApi.sociology().findGuild("earth_engineering:industrial_engineers_corps").isPresent());
    }

    @Test
    void allBlockTexturesAreStrictly16x16() throws IOException {
        Path blockTexDir = Path.of("src/main/resources/assets/earth_engineering/textures/block");
        try (var stream = Files.list(blockTexDir)) {
            var pngs = stream.filter(p -> p.toString().endsWith(".png")).toList();
            assertTrue(pngs.size() >= 9, "Expected at least 9 block PNGs");
            for (Path p : pngs) {
                var img = ImageIO.read(p.toFile());
                assertEquals(16, img.getWidth(), "Block texture must be 16px wide: " + p);
                assertEquals(16, img.getHeight(), "Block texture must be 16px tall: " + p);
            }
        }
    }
}
