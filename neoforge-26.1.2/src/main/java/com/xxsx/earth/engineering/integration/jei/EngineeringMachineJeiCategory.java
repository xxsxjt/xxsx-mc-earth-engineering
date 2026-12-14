package com.xxsx.earth.engineering.integration.jei;

import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlockEntities;
import com.xxsx.earth.engineering.EngineeringItems;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.EngineeringRecipe;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/**
 * Optional JEI category directly powered by EngineeringRecipeCatalog (single source of truth).
 */
public final class EngineeringMachineJeiCategory implements IRecipeCategory<EngineeringRecipe> {
    public static final IRecipeType<EngineeringRecipe> BOILER_TYPE =
            IRecipeType.create(EarthEngineering.MODID, "steam_boiler", EngineeringRecipe.class);
    public static final IRecipeType<EngineeringRecipe> TURBINE_TYPE =
            IRecipeType.create(EarthEngineering.MODID, "steam_turbine", EngineeringRecipe.class);
    public static final IRecipeType<EngineeringRecipe> CRUSHER_TYPE =
            IRecipeType.create(EarthEngineering.MODID, "ore_crusher", EngineeringRecipe.class);

    private final MachineKind kind;
    private final IRecipeType<EngineeringRecipe> recipeType;
    private final IDrawableStatic background;
    private final IDrawable icon;
    private final ItemStack stationStack;

    public EngineeringMachineJeiCategory(IGuiHelper guiHelper, MachineKind kind, ItemLike stationBlock) {
        this.kind = kind;
        this.recipeType = typeFor(kind);
        this.background = guiHelper.createBlankDrawable(168, 66);
        this.icon = guiHelper.createDrawableItemLike(stationBlock);
        this.stationStack = new ItemStack(stationBlock);
    }

    public static IRecipeType<EngineeringRecipe> typeFor(MachineKind kind) {
        return switch (kind) {
            case STEAM_BOILER -> BOILER_TYPE;
            case STEAM_TURBINE -> TURBINE_TYPE;
            case ORE_CRUSHER -> CRUSHER_TYPE;
        };
    }

    @Override
    public IRecipeType<EngineeringRecipe> getRecipeType() { return recipeType; }

    @Override
    public Component getTitle() { return Component.translatable(kind.jeiCategoryKey()); }

    @Override
    public int getWidth() { return background.getWidth(); }

    @Override
    public int getHeight() { return background.getHeight(); }

    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, EngineeringRecipe recipe, IFocusGroup focuses) {
        ItemStack input = EngineeringBlockEntities.stackForId(recipe.inputId(), 1);
        builder.addSlot(RecipeIngredientRole.INPUT, 8, 18)
                .add(input)
                .setStandardSlotBackground();

        if (kind == MachineKind.STEAM_BOILER) {
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 18)
                    .addItemStacks(List.of(
                            new ItemStack(Items.COAL),
                            new ItemStack(Items.CHARCOAL),
                            new ItemStack(Items.CAMPFIRE)))
                    .setStandardSlotBackground();
        } else if (kind == MachineKind.STEAM_TURBINE) {
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 18)
                    .add(new ItemStack(EngineeringItems.COPPER_COIL.get()))
                    .setStandardSlotBackground();
        } else if (kind == MachineKind.ORE_CRUSHER) {
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 18)
                    .addItemStacks(List.of(
                            new ItemStack(EngineeringItems.STEAM_TURBINE_ITEM.get()),
                            new ItemStack(EngineeringItems.CAPACITOR_CELL.get()),
                            new ItemStack(EngineeringItems.ENGINEER_WRENCH.get())))
                    .setStandardSlotBackground();
        }

        builder.addSlot(RecipeIngredientRole.CRAFTING_STATION, 68, 18)
                .add(stationStack)
                .setStandardSlotBackground();

        if (recipe.hasPrimaryOutput()) {
            ItemStack out0 = EngineeringBlockEntities.stackForId(recipe.out0Id(), recipe.out0Count());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 114, 18)
                    .add(out0)
                    .setOutputSlotBackground();
        }

        if (recipe.hasSecondaryOutput()) {
            ItemStack out1 = EngineeringBlockEntities.stackForId(recipe.out1Id(), recipe.out1Count());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 142, 18)
                    .add(out1)
                    .setStandardSlotBackground();
        }
    }

    @Override
    public void draw(EngineeringRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor g, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        String header = Component.translatable(kind.titleKey()).getString()
                + (recipe.waterMbGain() > 0 ? " · +" + recipe.waterMbGain() + " mB" : " · " + String.format("%.1fs", recipe.processTicks() / 20.0));
        g.text(font, header, 4, 3, 0xFFFFC870);
        g.text(font, "+", 26, 23, 0xFFE8DFAF);
        g.text(font, "@", 56, 23, 0xFFAAD8FF);
        g.text(font, "->", 94, 23, 0xFFFFD98A);

        String note = Component.translatable(recipe.noteKey()).getString();
        if (font.width(note) > 160) {
            note = font.plainSubstrByWidth(note, 156) + "...";
        }
        g.text(font, note, 4, 48, 0xFFE6E6E6);
    }
}
