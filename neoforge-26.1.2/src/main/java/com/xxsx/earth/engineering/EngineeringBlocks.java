package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class EngineeringBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EarthEngineering.MODID);

    public static final DeferredBlock<Block> STEAM_BOILER = BLOCKS.registerBlock(
            "steam_boiler", SteamBoilerBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f, 7.0f).sound(SoundType.METAL).requiresCorrectToolForDrops());

    public static final DeferredBlock<Block> STEAM_TURBINE = BLOCKS.registerBlock(
            "steam_turbine", SteamTurbineBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f, 7.0f).sound(SoundType.COPPER).requiresCorrectToolForDrops());

    public static final DeferredBlock<Block> ORE_CRUSHER = BLOCKS.registerBlock(
            "ore_crusher", OreCrusherBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.5f, 8.0f).sound(SoundType.ANVIL).requiresCorrectToolForDrops());

    public static final DeferredBlock<Block> STEEL_TRUSS = BLOCKS.registerBlock(
            "steel_truss", SteelTrussBlock::new,
            () -> BlockBehaviour.Properties.of().strength(3.5f, 9.0f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops());

    private EngineeringBlocks() {}

    static double[] queryHeatBelow(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        String id = BuiltInRegistries.BLOCK.getKey(below.getBlock()).toString();
        var spec = EarthCoreApi.engineering().findHeatSource(id);
        if (spec.isPresent()) {
            return new double[] { spec.get().heatOutputWatts(), spec.get().maxTempCelsius() };
        }
        if (below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE)) {
            return new double[] { 780.0, 620.0 };
        }
        if (id.contains("forge_hearth")) {
            return new double[] { 1850.0, 1450.0 };
        }
        if (id.contains("spirit_fire") || id.contains("alchemy_furnace")) {
            return new double[] { 1500.0, 1200.0 };
        }
        return new double[] { 0.0, 25.0 };
    }

    static boolean hasPressurizedBoilerNeighbor(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockState ns = level.getBlockState(pos.relative(dir));
            if (ns.is(STEAM_BOILER.get()) && ns.getValue(SteamBoilerBlock.PRESSURIZED)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasActiveTurbineNeighbor(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockState ns = level.getBlockState(pos.relative(dir));
            if (ns.is(STEAM_TURBINE.get()) && ns.getValue(SteamTurbineBlock.RUNNING)) {
                return true;
            }
        }
        return false;
    }

    public static final class SteamBoilerBlock extends Block {
        public static final BooleanProperty PRESSURIZED = BooleanProperty.create("pressurized");

        public SteamBoilerBlock(Properties props) {
            super(props);
            this.registerDefaultState(this.stateDefinition.any().setValue(PRESSURIZED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(PRESSURIZED);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            double[] heat = queryHeatBelow(level, pos);
            if (stack.is(Items.WATER_BUCKET)) {
                if (heat[1] < 100.0) {
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_need_heat"));
                    return InteractionResult.CONSUME;
                }
                player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                level.setBlock(pos, state.setValue(PRESSURIZED, true), 3);
                double bar = EarthCoreApi.engineering().steamPressureBar(heat[1]);
                playFx(level, pos, SoundEvents.FIRE_EXTINGUISH, ParticleTypes.CLOUD);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_pressurized", String.format("%.1f", bar), (int) heat[1]));
                return InteractionResult.SUCCESS;
            }
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get()) || stack.is(EngineeringItems.ENGINEER_WRENCH.get())) {
                double bar = state.getValue(PRESSURIZED) ? EarthCoreApi.engineering().steamPressureBar(heat[1]) : 0.0;
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_status",
                        state.getValue(PRESSURIZED) ? "PRESSURIZED" : "COLD",
                        String.format("%.1f", bar), (int) heat[0]));
                return InteractionResult.SUCCESS;
            }
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_hint"));
            return InteractionResult.CONSUME;
        }
    }

    public static final class SteamTurbineBlock extends Block {
        public static final BooleanProperty RUNNING = BooleanProperty.create("running");

        public SteamTurbineBlock(Properties props) {
            super(props);
            this.registerDefaultState(this.stateDefinition.any().setValue(RUNNING, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(RUNNING);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            boolean steam = hasPressurizedBoilerNeighbor(level, pos);
            if (!steam) {
                level.setBlock(pos, state.setValue(RUNNING, false), 3);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.turbine_need_boiler"));
                return InteractionResult.CONSUME;
            }
            level.setBlock(pos, state.setValue(RUNNING, true), 3);
            double bar = EarthCoreApi.engineering().steamPressureBar(420.0);
            double rpm = EngineeringMath.turbineRpm(bar);
            double watts = EngineeringMath.electricalWatts(1200.0, 420.0);
            if (stack.is(EngineeringItems.CAPACITOR_CELL.get())) {
                stack.setDamageValue(0);
                playFx(level, pos, SoundEvents.BEACON_POWER_SELECT, ParticleTypes.ELECTRIC_SPARK);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.capacitor_charged", (int) watts));
                return InteractionResult.SUCCESS;
            }
            playFx(level, pos, SoundEvents.PISTON_EXTEND, ParticleTypes.CLOUD);
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.turbine_running", (int) rpm, (int) watts));
            return InteractionResult.SUCCESS;
        }
    }

    public static final class OreCrusherBlock extends Block {
        public OreCrusherBlock(Properties props) { super(props); }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            boolean powered = hasActiveTurbineNeighbor(level, pos) || hasPressurizedBoilerNeighbor(level, pos) || level.hasNeighborSignal(pos);
            boolean manualWrench = player.getOffhandItem().is(EngineeringItems.ENGINEER_WRENCH.get());
            if (!powered && !manualWrench) {
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_need_power"));
                return InteractionResult.CONSUME;
            }
            if (stack.is(Items.RAW_IRON) || stack.is(Items.RAW_COPPER) || stack.is(Items.RAW_GOLD)) {
                stack.shrink(1);
                int yield = EngineeringMath.crushingYield(powered);
                giveOrDrop(player, new ItemStack(EngineeringItems.CRUSHED_ORE_PACK.get(), yield));
                playFx(level, pos, SoundEvents.ANVIL_LAND, ParticleTypes.CRIT);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.crushed_ore", yield));
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE)) {
                stack.shrink(1);
                giveOrDrop(player, new ItemStack(Items.GRAVEL, 1));
                giveOrDrop(player, new ItemStack(Items.SAND, 1));
                playFx(level, pos, SoundEvents.STONE_BREAK, ParticleTypes.SMOKE);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.crushed_stone"));
                return InteractionResult.SUCCESS;
            }
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_hint"));
            return InteractionResult.CONSUME;
        }
    }

    public static final class SteelTrussBlock extends Block {
        public SteelTrussBlock(Properties props) { super(props); }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (stack.is(EngineeringItems.ENGINEER_WRENCH.get()) || stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                int connected = 1;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos cur = pos.relative(d);
                    for (int i = 0; i < 6 && level.getBlockState(cur).is(STEEL_TRUSS.get()); i++) {
                        connected++;
                        cur = cur.relative(d);
                    }
                }
                double sf = EngineeringMath.trussSafetyFactor(Math.max(1, connected), connected);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.truss_inspect", connected, String.format("%.2f", sf)));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
    }

    static void giveOrDrop(Player player, ItemStack reward) {
        if (!player.getInventory().add(reward)) player.drop(reward, false);
    }

    static void playFx(Level level, BlockPos pos, net.minecraft.sounds.SoundEvent sound,
                       net.minecraft.core.particles.SimpleParticleType particle) {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.8f, 1.0f);
        if (level instanceof ServerLevel sl) {
            sl.sendParticles(particle, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 10, 0.25, 0.15, 0.25, 0.02);
        }
    }
}
