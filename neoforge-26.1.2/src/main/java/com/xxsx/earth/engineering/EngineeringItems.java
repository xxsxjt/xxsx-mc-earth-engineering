package com.xxsx.earth.engineering;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class EngineeringItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(EarthEngineering.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, EarthEngineering.MODID);

    public static final DeferredItem<net.minecraft.world.item.BlockItem> STEAM_BOILER_ITEM =
            ITEMS.registerSimpleBlockItem("steam_boiler", EngineeringBlocks.STEAM_BOILER);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> STEAM_TURBINE_ITEM =
            ITEMS.registerSimpleBlockItem("steam_turbine", EngineeringBlocks.STEAM_TURBINE);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> ORE_CRUSHER_ITEM =
            ITEMS.registerSimpleBlockItem("ore_crusher", EngineeringBlocks.ORE_CRUSHER);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> STEEL_TRUSS_ITEM =
            ITEMS.registerSimpleBlockItem("steel_truss", EngineeringBlocks.STEEL_TRUSS);

    public static final DeferredItem<Item> ENGINEER_WRENCH =
            ITEMS.registerSimpleItem("engineer_wrench", () -> new Item.Properties().stacksTo(1).durability(320));
    public static final DeferredItem<Item> PRESSURE_GAUGE =
            ITEMS.registerItem("pressure_gauge", PressureGaugeItem::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> COPPER_COIL =
            ITEMS.registerSimpleItem("copper_coil", () -> new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> CRUSHED_ORE_PACK =
            ITEMS.registerSimpleItem("crushed_ore_pack", () -> new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> CRUSHED_COPPER_DUST =
            ITEMS.registerSimpleItem("crushed_copper_dust", () -> new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> CRUSHED_GOLD_DUST =
            ITEMS.registerSimpleItem("crushed_gold_dust", () -> new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> CAPACITOR_CELL =
            ITEMS.registerItem("capacitor_cell", CapacitorCellItem::new, () -> new Item.Properties().stacksTo(1).durability(16));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = TABS.register("main", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.earth_engineering"))
                    .icon(() -> new ItemStack(ENGINEER_WRENCH.get()))
                    .displayItems((params, output) -> {
                        output.accept(STEAM_BOILER_ITEM.get());
                        output.accept(STEAM_TURBINE_ITEM.get());
                        output.accept(ORE_CRUSHER_ITEM.get());
                        output.accept(STEEL_TRUSS_ITEM.get());
                        output.accept(ENGINEER_WRENCH.get());
                        output.accept(PRESSURE_GAUGE.get());
                        output.accept(COPPER_COIL.get());
                        output.accept(CRUSHED_ORE_PACK.get());
                        output.accept(CRUSHED_COPPER_DUST.get());
                        output.accept(CRUSHED_GOLD_DUST.get());
                        output.accept(CAPACITOR_CELL.get());
                    })
                    .build());

    private EngineeringItems() {}

    /**
     * Friendly-fire-safe offensive targeting guard: NEVER fries villagers, tamed pets,
     * allied players, or peaceful livestock.
     */
    public static boolean isValidOffensiveTarget(LivingEntity target, Player user) {
        if (target == null || target == user || !target.isAlive()) return false;
        if (target instanceof AbstractVillager) return false;
        if (target instanceof TamableAnimal tamable && tamable.isTame()) return false;
        if (user.isAlliedTo(target)) return false;
        if (target instanceof Enemy) return true;
        return target instanceof Mob mob && mob.getTarget() == user;
    }

    /**
     * Industrial Pressure & Diagnostic Gauge:
     * Operates strictly on Engineering blocks (diagnostic particles + Boiler Steam Bypass Surge + Steel Truss span check).
     * Never spams dev telemetry popups when clicking empty air.
     */
    public static final class PressureGaugeItem extends Item {
        public PressureGaugeItem(Properties props) { super(props); }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }
    }

    /**
     * Portable Arc Capacitor Cell:
     * - Recharges inside Steam Turbine GUI or by Right-Clicking a Turbine with >= 300 W stored
     * - Powers Ore Crusher at 3x yield in Slot 1
     * - Field discharge: hits hostile targets within 5 blocks with branching electric arcs (friendly-fire safe, never wastes charge on empty air unless sneaking)
     */
    public static final class CapacitorCellItem extends Item {
        public CapacitorCellItem(Properties props) { super(props); }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getDamageValue() >= stack.getMaxDamage() - 1 && !player.isCreative()) {
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.45F, 0.7F);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.capacitor_empty"));
                return InteractionResult.CONSUME;
            }
            if (level instanceof ServerLevel sl) {
                AABB area = player.getBoundingBox().inflate(5.0);
                var targets = sl.getEntitiesOfClass(LivingEntity.class, area, e -> isValidOffensiveTarget(e, player));
                if (targets.isEmpty() && !player.isShiftKeyDown()) {
                    sl.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.35F, 1.1F);
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.capacitor_no_hostiles"));
                    return InteractionResult.CONSUME;
                }
                int hit = 0;
                for (LivingEntity target : targets) {
                    target.hurtServer(sl, sl.damageSources().lightningBolt(), 7.0f);
                    target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 1));
                    target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
                    for (int step = 1; step <= 6; step++) {
                        double t = step / 6.0D;
                        double ax = player.getX() + (target.getX() - player.getX()) * t;
                        double ay = (player.getY() + 1.0D) + ((target.getY() + 1.0D) - (player.getY() + 1.0D)) * t;
                        double az = player.getZ() + (target.getZ() - player.getZ()) * t;
                        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, ax, ay, az, 2, 0.08, 0.08, 0.08, 0.02);
                    }
                    hit++;
                }
                player.getCooldowns().addCooldown(stack, 25);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0, player.getZ(), 24, 1.5, 0.6, 1.5, 0.08);
                sl.playSound(null, player.blockPosition(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
                if (!player.isCreative()) {
                    stack.setDamageValue(Math.min(stack.getMaxDamage() - 1, stack.getDamageValue() + 2));
                }
                if (hit > 0) {
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.capacitor_discharge", hit));
                }
            }
            return InteractionResult.SUCCESS;
        }
    }
}
