package com.xxsx.earth.engineering.client;

import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlockEntities;
import com.xxsx.earth.engineering.EngineeringItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Client-side wiring for Earth: Engineering v0.9.5:
 * registers Vanilla+ EngineeringMachineScreen, 3D BERs, and comprehensive item/machine tooltips.
 */
public final class EarthEngineeringClient {
    private EarthEngineeringClient() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(EarthEngineeringClient::registerMenuScreens);
        modBus.addListener(EarthEngineeringClient::registerBlockEntityRenderers);
        NeoForge.EVENT_BUS.addListener(EarthEngineeringClient::onTooltip);
    }

    private static void registerBlockEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(EngineeringBlockEntities.STEAM_BOILER_BE.get(), EngineeringBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(EngineeringBlockEntities.STEAM_TURBINE_BE.get(), EngineeringBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(EngineeringBlockEntities.ORE_CRUSHER_BE.get(), EngineeringBlockEntityRenderer::new);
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
        } else if (event.getItemStack().is(EngineeringItems.ENGINEER_WRENCH.get())) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.engineer_wrench").withStyle(ChatFormatting.YELLOW));
        } else if (event.getItemStack().is(EngineeringItems.PRESSURE_GAUGE.get())) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.pressure_gauge").withStyle(ChatFormatting.AQUA));
        } else if (event.getItemStack().is(EngineeringItems.COPPER_COIL.get())) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.copper_coil").withStyle(ChatFormatting.GRAY));
        } else if (event.getItemStack().is(EngineeringItems.CAPACITOR_CELL.get())) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.capacitor_cell").withStyle(ChatFormatting.AQUA));
        } else if (event.getItemStack().is(EngineeringItems.CRUSHED_ORE_PACK.get())
                || event.getItemStack().is(EngineeringItems.CRUSHED_COPPER_DUST.get())
                || event.getItemStack().is(EngineeringItems.CRUSHED_GOLD_DUST.get())) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.crushed_dust").withStyle(ChatFormatting.GREEN));
        }
    }
}
