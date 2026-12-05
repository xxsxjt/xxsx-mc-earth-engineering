package com.xxsx.earth.engineering.client;

import com.xxsx.earth.engineering.EarthEngineering;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@EventBusSubscriber(modid = EarthEngineering.MODID, value = Dist.CLIENT)
public final class EarthEngineeringClient {
    private EarthEngineeringClient() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        String key = event.getItemStack().getItem().getDescriptionId();
        if (key.startsWith("item.earth_engineering.") || key.startsWith("block.earth_engineering.")) {
            event.getToolTip().add(Component.translatable("tooltip.earth_engineering.discipline").withStyle(ChatFormatting.GOLD));
        }
    }
}
