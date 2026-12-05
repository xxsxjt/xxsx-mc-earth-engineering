package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.core.compat.ThirdPartyCompatSpec;
import com.xxsx.earth.core.energy.EnergyConservationPolicy;
import com.xxsx.earth.core.energy.EnergyDomain;
import com.xxsx.earth.core.energy.EnergyTypeSpec;
import com.xxsx.earth.core.engineering.KineticLoadSpec;
import com.xxsx.earth.core.sociology.CivicGuildSpec;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class EngineeringEnergyBridge {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean(false);
    public static final String STEAM_ENTHALPY_ID = "earth_engineering:steam_pressure";

    private EngineeringEnergyBridge() {}

    public static void registerAll() {
        if (!REGISTERED.compareAndSet(false, true)) return;

        EarthCoreApi.energies().registerType(new EnergyTypeSpec(
                STEAM_ENTHALPY_ID,
                EnergyDomain.THERMAL,
                "bar",
                EnergyConservationPolicy.DISSIPATIVE,
                0xD9E6F2,
                "energy.earth_engineering.steam_pressure",
                Set.of("steam", "rankine", "thermal_pressure")
        ));

        EarthCoreApi.engineering().registerKineticLoad(new KineticLoadSpec(
                "earth_engineering:steam_turbine",
                "earth_engineering",
                240.0, 42.0, EnergyDomain.ELECTRICAL,
                "Steam turbine shaft converting saturated steam pressure into rotational electrical output"
        ));
        EarthCoreApi.engineering().registerKineticLoad(new KineticLoadSpec(
                "earth_engineering:ore_crusher",
                "earth_engineering",
                90.0, 85.0, EnergyDomain.MECHANICAL,
                "Heavy jaw crusher pulverizing raw ores into crushed ore packs"
        ));

        EarthCoreApi.sociology().registerGuild(new CivicGuildSpec(
                "earth_engineering:industrial_engineers_corps",
                "earth_engineering",
                "Industrial Engineers Corps",
                "ENG",
                1.25,
                "Civic guild maintaining steam works, structural bridges, and mechanized ore processing"
        ));

        EarthCoreApi.thirdPartyCompat().register(new ThirdPartyCompatSpec(
                "earth_engineering:create_kinetic", "create", "earth_engineering",
                "kinetic_power", "compat.earth_engineering.create",
                Set.of("steam_boiler_sync", "rotational_rpm")
        ));
        EarthCoreApi.thirdPartyCompat().register(new ThirdPartyCompatSpec(
                "earth_engineering:ae2_grid", "ae2", "earth_engineering",
                "electrical_grid", "compat.earth_engineering.ae2",
                Set.of("capacitor_charge", "turbine_output")
        ));
        EarthCoreApi.thirdPartyCompat().register(new ThirdPartyCompatSpec(
                "earth_engineering:gtceu_steam", "gtceu", "earth_engineering",
                "steam_machinery", "compat.earth_engineering.gtceu",
                Set.of("boiler_pressure", "ore_maceration")
        ));
    }
}
