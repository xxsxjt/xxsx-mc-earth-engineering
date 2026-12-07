package com.xxsx.earth.engineering;

import com.mojang.brigadier.Command;
import com.mojang.logging.LogUtils;
import com.xxsx.earth.core.api.v1.EarthCoreApi;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;

@Mod(EarthEngineering.MODID)
public final class EarthEngineering {
    public static final String MODID = "earth_engineering";
    public static final String VERSION = "0.3.0";
    public static final Logger LOGGER = LogUtils.getLogger();

    public EarthEngineering(IEventBus modBus) {
        EngineeringBlocks.BLOCKS.register(modBus);
        EngineeringBlockEntities.BLOCK_ENTITY_TYPES.register(modBus);
        EngineeringItems.ITEMS.register(modBus);
        EngineeringItems.TABS.register(modBus);
        EngineeringEnergyBridge.registerAll();
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        LOGGER.info("[earth_engineering] loaded v{} ({} boiler heat sources, {} kinetic loads)",
                VERSION,
                EarthCoreApi.engineering().allHeatSources().size(),
                EarthCoreApi.engineering().allKineticLoads().size());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("engineering")
                        .then(Commands.literal("inspect").executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[Earth: Engineering v" + VERSION + "] Heat sources=" + EarthCoreApi.engineering().allHeatSources().size()
                                            + ", Kinetic loads=" + EarthCoreApi.engineering().allKineticLoads().size()
                                            + " | Persistent machines: steam_boiler, steam_turbine, ore_crusher, steel_truss"), false);
                            return Command.SINGLE_SUCCESS;
                        }))
        );
    }
}
