package com.xxsx.earth.engineering;

/**
 * Pure Rankine steam cycle, firebox thermodynamics, turbine RPM/electrical output,
 * crushing yield, and truss structural span math.
 */
public final class EngineeringMath {
    private EngineeringMath() {}

    /**
     * Carnot-bounded practical steam turbine efficiency (0.0 to 0.48).
     */
    public static double rankineEfficiency(double boilerTempC, double ambientTempC) {
        if (boilerTempC <= Math.max(100.0, ambientTempC)) return 0.0;
        double hotK = boilerTempC + 273.15;
        double coldK = ambientTempC + 273.15;
        double carnot = 1.0 - (coldK / hotK);
        return Math.round(Math.min(0.48, carnot * 0.62) * 1000.0) / 1000.0;
    }

    /**
     * Computes turbine rotational speed (RPM) from saturated steam pressure (bar).
     */
    public static double turbineRpm(double steamPressureBar) {
        if (steamPressureBar <= 0.5) return 0.0;
        return Math.round(Math.min(3600.0, 180.0 * Math.sqrt(steamPressureBar)) * 10.0) / 10.0;
    }

    /**
     * Computes electrical output watts from boiler thermal watts and Rankine efficiency.
     */
    public static double electricalWatts(double thermalWatts, double boilerTempC) {
        double eff = rankineEfficiency(boilerTempC, 25.0);
        return Math.round(thermalWatts * eff * 10.0) / 10.0;
    }

    /**
     * Proportional turbine generation per 10-tick step from real drawn steam bar,
     * boiler temperature, and optional Copper Coil stator excitation (+35%).
     */
    public static double turbineGeneratedWatts(double drawnBar, double steamTempC, boolean hasExcitationCoil) {
        if (drawnBar <= 0.2) return 0.0;
        double effectiveTemp = Math.max(140.0, steamTempC);
        double thermalWatts = drawnBar * 560.0;
        double baseWatts = electricalWatts(thermalWatts, effectiveTemp);
        double excitation = hasExcitationCoil ? 1.35 : 1.0;
        return Math.round(baseWatts * excitation * 10.0) / 10.0;
    }

    /**
     * Internal boiler firebox burn duration in ticks for supported solid fuels.
     */
    public static int fireboxBurnTicks(String itemId) {
        if (itemId == null) return 0;
        return switch (itemId) {
            case "minecraft:coal" -> 800;
            case "minecraft:charcoal" -> 600;
            case "minecraft:coal_block" -> 7200;
            default -> 0;
        };
    }

    /**
     * Effective boiler temperature combining external heat source below with internal firebox combustion.
     */
    public static double boilerEffectiveTemp(double externalHeatC, boolean fireboxLit) {
        if (!fireboxLit) return Math.max(25.0, externalHeatC);
        if (externalHeatC < 100.0) return 540.0;
        return Math.min(1350.0, externalHeatC + 320.0);
    }

    public static boolean isBoilerHighPressureSweetSpot(double steamBar) {
        return steamBar >= 12.0 && steamBar < 17.5;
    }

    public static boolean isBoilerOverpressured(double steamBar) {
        return steamBar >= 17.5;
    }

    /**
     * Computes structural safety factor for a horizontal steel truss span (1.0+ is safe).
     */
    public static double trussSafetyFactor(int unsupportedBlocks, int steelTrussCount) {
        double maxSpan = 6.0 + steelTrussCount * 3.5;
        if (unsupportedBlocks <= 0) return 10.0;
        return Math.round((maxSpan / unsupportedBlocks) * 100.0) / 100.0;
    }

    /**
     * Crushing ore yield: steam/powered crush yields 3 crushed ore packs; manual wrench yields 2.
     */
    public static int crushingYield(boolean poweredByTurbine) {
        return poweredByTurbine ? 3 : 2;
    }

    /**
     * Yield scaling for raw ores (base 3 -> 3 powered / 2 manual) and silk-touched copper ore blocks (base 4 -> 4 powered / 3 manual).
     */
    public static int crushingYieldForBase(int basePoweredCount, boolean poweredByGridOrCap) {
        if (basePoweredCount <= 2) return basePoweredCount;
        return poweredByGridOrCap ? basePoweredCount : Math.max(2, basePoweredCount - 1);
    }

    public static double stepBoilerPressure(double currentBar, int waterMb, double heatCelsius) {
        if (waterMb <= 0 || heatCelsius < 100.0) {
            return Math.max(0.0, currentBar - 0.15);
        }
        double targetBar = Math.min(18.0, Math.max(1.0, (heatCelsius - 100.0) / 45.0));
        if (currentBar < targetBar) {
            return Math.min(targetBar, currentBar + 0.25);
        }
        return Math.max(targetBar, currentBar - 0.05);
    }

    /**
     * Stateless per-tick Steam Turbine GUI status resolution so STATUS_OUTPUT_FULL
     * clears immediately once the blocked output/input slot is freed.
     */
    public static int resolveTurbineStatus(boolean charging, boolean outputBlocked, double rpm, double storedWatts) {
        if (charging) return EngineeringBlockEntities.STATUS_RUNNING;
        if (outputBlocked) return EngineeringBlockEntities.STATUS_OUTPUT_FULL;
        if (rpm > 50.0) return EngineeringBlockEntities.STATUS_PRESSURIZED;
        return storedWatts >= 100.0 ? EngineeringBlockEntities.STATUS_IDLE : EngineeringBlockEntities.STATUS_NEED_STEAM;
    }

    /**
     * Computes a viewport-safe X coordinate for the side Recipe Guide panel:
     * prefers left of the machine GUI, flips right if left would clip off-screen and right fits,
     * and clamps within [4, max(4, screenWidth - guideWidth - 4)].
     */
    public static int computeGuidePanelX(int leftPos, int imageWidth, int screenWidth, int guideWidth) {
        int leftCandidate = leftPos - guideWidth - 4;
        if (leftCandidate >= 4) {
            return leftCandidate;
        }
        int rightCandidate = leftPos + imageWidth + 4;
        if (rightCandidate + guideWidth <= screenWidth - 4) {
            return rightCandidate;
        }
        int maxX = Math.max(4, screenWidth - guideWidth - 4);
        return Math.max(4, Math.min(maxX, leftCandidate));
    }
}
