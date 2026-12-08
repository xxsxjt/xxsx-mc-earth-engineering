package com.xxsx.earth.engineering.integration.jei;

import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlocks;
import com.xxsx.earth.engineering.EngineeringItems;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Optional JEI plugin for Earth: Engineering v0.4.0.
 * Exposes Steam Boiler feedwater, Steam Turbine capacitor charging, and Ore Crusher pulverizing
 * without requiring JEI at runtime (compileOnly dependency).
 */
@JeiPlugin
public final class EngineeringJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return EarthEngineering.id("jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new EngineeringMachineJeiCategory(guiHelper, MachineKind.STEAM_BOILER, EngineeringBlocks.STEAM_BOILER.get()),
                new EngineeringMachineJeiCategory(guiHelper, MachineKind.STEAM_TURBINE, EngineeringBlocks.STEAM_TURBINE.get()),
                new EngineeringMachineJeiCategory(guiHelper, MachineKind.ORE_CRUSHER, EngineeringBlocks.ORE_CRUSHER.get())
        );
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (MachineKind kind : MachineKind.values()) {
            registration.addRecipes(
                    EngineeringMachineJeiCategory.typeFor(kind),
                    EngineeringRecipeCatalog.recipesFor(kind)
            );
        }

        registration.addItemStackInfo(
                new ItemStack(EngineeringItems.PRESSURE_GAUGE.get()),
                Component.translatable("jei.earth_engineering.info.pressure_gauge").withStyle(ChatFormatting.GOLD)
        );
        registration.addItemStackInfo(
                new ItemStack(EngineeringItems.CAPACITOR_CELL.get()),
                Component.translatable("jei.earth_engineering.info.capacitor_cell").withStyle(ChatFormatting.AQUA)
        );
        registration.addItemStackInfo(
                new ItemStack(EngineeringItems.ENGINEER_WRENCH.get()),
                Component.translatable("jei.earth_engineering.info.engineer_wrench").withStyle(ChatFormatting.YELLOW)
        );
        registration.addItemStackInfo(
                new ItemStack(EngineeringItems.STEEL_TRUSS_ITEM.get()),
                Component.translatable("jei.earth_engineering.info.steel_truss").withStyle(ChatFormatting.GRAY)
        );
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addCraftingStation(EngineeringMachineJeiCategory.BOILER_TYPE, EngineeringBlocks.STEAM_BOILER.get());
        registration.addCraftingStation(EngineeringMachineJeiCategory.TURBINE_TYPE, EngineeringBlocks.STEAM_TURBINE.get());
        registration.addCraftingStation(EngineeringMachineJeiCategory.CRUSHER_TYPE, EngineeringBlocks.ORE_CRUSHER.get());
    }
}
