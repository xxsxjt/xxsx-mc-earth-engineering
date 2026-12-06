package com.xxsx.earth.engineering;

/**
 * Pure Rankine steam cycle, turbine RPM/electrical output, crushing yield, and truss structural span math.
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
     * Computes structural safety factor for a horizontal steel truss span (1.0+ is safe).
     */
    public static double trussSafetyFactor(int unsupportedBlocks, int steelTrussCount) {
        double maxSpan = 6.0 + steelTrussCount * 3.5;
        if (unsupportedBlocks <= 0) return 10.0;
        return Math.round((maxSpan / unsupportedBlocks) * 100.0) / 100.0;
    }

    /**
     * Crushing ore yield: steam/powered crush yields 2-3 crushed ore packs; manual crank yields 2.
     */
    public static int crushingYield(boolean poweredByTurbine) {
        return poweredByTurbine ? 3 : 2;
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
}
