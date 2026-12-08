package com.xxsx.earth.engineering.client;

import com.xxsx.earth.engineering.EarthEngineering;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Client-side wiring for Earth: Engineering v0.4.0:
 * registers Vanilla+ EngineeringMachineScreen and informative facility tooltips.
 */
public final class EarthEngineeringClient {
    private EarthEngineeringClient() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(EarthEngineeringClient::registerMenuScreens);
        NeoForge.EVENT_BUS.addListener(EarthEngineeringClient::onTooltip);
    }

    private static void registerMenuScreens(RegisterMenuScreensEvent event) {
        event.register(EarthEngineering.ENGINEERING_MACHINE_MENU.get(), EngineeringMachineScreen::new);
    }

    private static void onTooltip(ItemTooltipEvent event) {
        String key = event.getItemStack().getItem().getDescriptionId();
        if (key.startsWith("item.earth_engineering.") || key.startsWith("block.earth_engineering.")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.discipline").withStyle(ChatFormatting.GOLD));
        }
        if (key.equals("block.earth_engineering.steam_boiler")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.steam_boiler").withStyle(ChatFormatting.GRAY));
        } else if (key.equals("block.earth_engineering.steam_turbine")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.steam_turbine").withStyle(ChatFormatting.GRAY));
        } else if (key.equals("block.earth_engineering.ore_crusher")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.ore_crusher").withStyle(ChatFormatting.GRAY));
        } else if (key.equals("block.earth_engineering.steel_truss")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.steel_truss").withStyle(ChatFormatting.GRAY));
        }
    }
}
