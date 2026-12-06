package com.xxsx.earth.engineering;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EngineeringStage8MachineTest {
    @Test
    void boilerPressureRisesWithHeatAndWaterAndDropsWhenCold() {
        double p1 = EngineeringMath.stepBoilerPressure(0.0, 1000, 520.0);
        assertTrue(p1 > 0.0);
        double p2 = EngineeringMath.stepBoilerPressure(p1, 0, 520.0);
        assertTrue(p2 < p1);
        double p3 = EngineeringMath.stepBoilerPressure(2.0, 1000, 20.0);
        assertTrue(p3 < 2.0);
    }

    @Test
    void metalSpecificCrushedDustRecipesExist() throws Exception {
        Path res = Path.of("src/main/resources");
        assertTrue(Files.readString(res.resolve("data/earth_engineering/recipe/smelt_crushed_copper.json")).contains("minecraft:copper_ingot"));
        assertTrue(Files.readString(res.resolve("data/earth_engineering/recipe/smelt_crushed_gold.json")).contains("minecraft:gold_ingot"));
        assertTrue(Files.readString(res.resolve("data/earth_engineering/recipe/blast_crushed_iron.json")).contains("minecraft:iron_ingot"));
    }
}
