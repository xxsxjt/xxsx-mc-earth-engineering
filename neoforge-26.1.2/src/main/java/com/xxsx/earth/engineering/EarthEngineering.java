package com.xxsx.earth.engineering;

import com.mojang.brigadier.Command;
import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.engineering.client.EarthEngineeringClient;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(EarthEngineering.MODID)
public final class EarthEngineering {
    public static final String MODID = "earth_engineering";
    public static final String VERSION = "0.9.5";
    public static final Logger LOGGER = LoggerFactory.getLogger(MODID);

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<EngineeringMachineMenu>> ENGINEERING_MACHINE_MENU =
            MENUS.register("engineering_machine", () -> IMenuTypeExtension.create(EngineeringMachineMenu::new));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    public EarthEngineering(IEventBus modBus) {
        EngineeringBlocks.BLOCKS.register(modBus);
        EngineeringBlockEntities.BLOCK_ENTITY_TYPES.register(modBus);
        EngineeringItems.ITEMS.register(modBus);
        EngineeringItems.TABS.register(modBus);
        MENUS.register(modBus);
        EngineeringEnergyBridge.registerAll();

        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            EarthEngineeringClient.register(modBus);
        }

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        LOGGER.info("[earth_engineering] loaded v{} ({} catalog processes, {} boiler heat sources, {} kinetic loads)",
                VERSION,
                EngineeringRecipeCatalog.all().size(),
                EarthCoreApi.engineering().allHeatSources().size(),
                EarthCoreApi.engineering().allKineticLoads().size());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("engineering")
                        .then(Commands.literal("inspect").executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[Earth: Engineering v" + VERSION + "] Catalog processes=" + EngineeringRecipeCatalog.all().size()
                                            + ", Heat sources=" + EarthCoreApi.engineering().allHeatSources().size()
                                            + ", Kinetic loads=" + EarthCoreApi.engineering().allKineticLoads().size()
                                            + " | Vanilla+ GUI machines: steam_boiler, steam_turbine, ore_crusher"), false);
                            return Command.SINGLE_SUCCESS;
                        }))
        );
    }
}
