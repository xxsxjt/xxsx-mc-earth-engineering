package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.engineering.EngineeringBlockEntities.AbstractEngineeringMachineBE;
import com.xxsx.earth.engineering.EngineeringBlockEntities.OreCrusherBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamBoilerBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamTurbineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Industrial machine blocks for Earth: Engineering v0.4.0.
 * SteamBoiler, SteamTurbine, and OreCrusher all open real Vanilla+ 256x256 GUIs via MenuProvider
 * and drop stored contents cleanly on break (zero placeholder right-click-text machines).
 */
public final class EngineeringBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EarthEngineering.MODID);

    public static final DeferredBlock<Block> STEAM_BOILER = BLOCKS.registerBlock(
            "steam_boiler",
            SteamBoilerBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().sound(SoundType.METAL)
    );

    public static final DeferredBlock<Block> STEAM_TURBINE = BLOCKS.registerBlock(
            "steam_turbine",
            SteamTurbineBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().sound(SoundType.METAL)
    );

    public static final DeferredBlock<Block> ORE_CRUSHER = BLOCKS.registerBlock(
            "ore_crusher",
            OreCrusherBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.2f).requiresCorrectToolForDrops().sound(SoundType.METAL)
    );

    public static final DeferredBlock<Block> STEEL_TRUSS = BLOCKS.registerBlock(
            "steel_truss",
            SteelTrussBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.5f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
    );

    private EngineeringBlocks() {}

    static double[] queryHeatBelow(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        String id = BuiltInRegistries.BLOCK.getKey(below.getBlock()).toString();
        var spec = EarthCoreApi.engineering().findHeatSource(id);
        if (spec.isPresent()) {
            return new double[]{spec.get().heatOutputWatts(), spec.get().maxTempCelsius()};
        }
        if (below.is(Blocks.LAVA)) return new double[]{1400.0, 1050.0};
        if (below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE) || below.is(Blocks.CAMPFIRE) || below.is(Blocks.MAGMA_BLOCK)) {
            return new double[]{700.0, 620.0};
        }
        if (id.contains("forge_hearth")) return new double[]{1800.0, 1300.0};
        return new double[]{0.0, 25.0};
    }

    private static InteractionResult openMachineMenu(Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE be) {
            sp.openMenu(be, buf -> buf.writeBlockPos(pos));
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private static void dropMachineContents(Level level, BlockPos pos, Block block) {
        if (level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE be) {
            Containers.dropContents(level, pos, (Container) be);
            level.updateNeighbourForOutputSignal(pos, block);
        }
    }

    public static final class SteamBoilerBlock extends Block implements EntityBlock {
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
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SteamBoilerBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.STEAM_BOILER_BE.get()
                    ? (lvl, p, st, be) -> SteamBoilerBlockEntity.serverTick(lvl, p, st, (SteamBoilerBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SteamBoilerBlockEntity be) {
                    double[] heat = queryHeatBelow(level, pos);
                    player.sendOverlayMessage(Component.translatable(
                            "message.earth_engineering.boiler_live_status",
                            be.waterMb(), String.format("%.1f", be.steamBar()), (int) heat[1]));
                    level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 1.3f);
                }
                return InteractionResult.SUCCESS;
            }
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            dropMachineContents(level, pos, this);
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        }
    }

    public static final class SteamTurbineBlock extends Block implements EntityBlock {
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
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SteamTurbineBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.STEAM_TURBINE_BE.get()
                    ? (lvl, p, st, be) -> SteamTurbineBlockEntity.serverTick(lvl, p, st, (SteamTurbineBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SteamTurbineBlockEntity be) {
                    player.sendOverlayMessage(Component.translatable(
                            "message.earth_engineering.turbine_running",
                            String.format("%.0f", be.rpm()), String.format("%.0f", be.storedWatts())));
                    level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 1.3f);
                }
                return InteractionResult.SUCCESS;
            }
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            dropMachineContents(level, pos, this);
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        }
    }

    public static final class OreCrusherBlock extends Block implements EntityBlock {
        public OreCrusherBlock(Properties props) {
            super(props);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new OreCrusherBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.ORE_CRUSHER_BE.get()
                    ? (lvl, p, st, be) -> OreCrusherBlockEntity.serverTick(lvl, p, st, (OreCrusherBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (!level.isClientSide() && level.getBlockEntity(pos) instanceof OreCrusherBlockEntity be) {
                    int pct = (be.progressTicks() * 100) / EngineeringBlockEntities.CRUSHER_PROCESS_TICKS;
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_status", pct));
                    level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 1.3f);
                }
                return InteractionResult.SUCCESS;
            }
            return openMachineMenu(level, pos, player);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            dropMachineContents(level, pos, this);
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        }
    }

    public static final class SteelTrussBlock extends Block {
        public SteelTrussBlock(Properties props) {
            super(props);
        }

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
                player.sendOverlayMessage(Component.translatable(
                        "message.earth_engineering.truss_inspect", connected, String.format("%.2f", sf)));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
    }
}
