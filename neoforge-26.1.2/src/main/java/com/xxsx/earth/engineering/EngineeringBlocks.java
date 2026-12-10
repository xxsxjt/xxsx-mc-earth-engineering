package com.xxsx.earth.engineering;

import net.minecraft.world.inventory.AbstractContainerMenu;
import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.engineering.EngineeringBlockEntities.AbstractEngineeringMachineBE;
import com.xxsx.earth.engineering.EngineeringBlockEntities.OreCrusherBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamBoilerBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamTurbineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Industrial machine blocks for Earth: Engineering v0.5.0:
 * - Sculpted 3D non-occluding machine silhouettes with FACING, Wrench rotation, steam/spark ambience
 * - Climbable open-lattice Steel Truss girders & Capacitor Cell recharge from running Steam Turbines
 */
public final class EngineeringBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EarthEngineering.MODID);

    public static final DeferredBlock<Block> STEAM_BOILER = BLOCKS.registerBlock(
            "steam_boiler",
            SteamBoilerBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> s.getValue(SteamBoilerBlock.PRESSURIZED) ? 9 : 0)
    );
    public static final DeferredBlock<Block> STEAM_TURBINE = BLOCKS.registerBlock(
            "steam_turbine",
            SteamTurbineBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> s.getValue(SteamTurbineBlock.RUNNING) ? 8 : 0)
    );
    public static final DeferredBlock<Block> ORE_CRUSHER = BLOCKS.registerBlock(
            "ore_crusher",
            OreCrusherBlock::new,
            () -> BlockBehaviour.Properties.of().strength(4.2f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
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

    private static boolean tryWrenchRotate(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (!stack.is(EngineeringItems.ENGINEER_WRENCH.get()) || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return false;
        }
        if (!level.isClientSide()) {
            if (player.isShiftKeyDown() && level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE be) {
                if (player.getCooldowns().isOnCooldown(stack)) {
                    return true;
                }
                if (be.applyWrenchOverclock()) {
                    player.getCooldowns().addCooldown(stack, 200);
                    level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.65F, 1.35F);
                    if (level instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.95, pos.getZ() + 0.5, 14, 0.3, 0.25, 0.3, 0.06);
                    }
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.wrench_overclock"));
                } else {
                    level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5F, 0.75F);
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.wrench_need_active"));
                }
                return true;
            }
            Direction next = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise();
            level.setBlock(pos, state.setValue(BlockStateProperties.HORIZONTAL_FACING, next), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.65F, 1.45F);
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5, 5, 0.2, 0.15, 0.2, 0.04);
            }
        }
        return true;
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
        level.updateNeighbourForOutputSignal(pos, block);
    }

    public static final class SteamBoilerBlock extends Block implements EntityBlock {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty PRESSURIZED = BooleanProperty.create("pressurized");
        private static final VoxelShape SHAPE = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 16.0D, 15.0D);

        public SteamBoilerBlock(Properties props) {
            super(props);
            this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PRESSURIZED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, PRESSURIZED);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(PRESSURIZED, false);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (!state.getValue(PRESSURIZED)) return;
            double x = pos.getX() + 0.5D + (random.nextDouble() - 0.5D) * 0.2D;
            double z = pos.getZ() + 0.5D + (random.nextDouble() - 0.5D) * 0.2D;
            level.addParticle(ParticleTypes.CLOUD, x, pos.getY() + 1.05D, z, 0.0D, 0.06D, 0.0D);
            if (random.nextFloat() < 0.35F) {
                level.addParticle(ParticleTypes.FLAME, x, pos.getY() + 0.16D, z, 0.0D, 0.01D, 0.0D);
            }
            if (random.nextFloat() < 0.1F) {
                level.playLocalSound(x, pos.getY() + 0.7D, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.22F, 1.65F, false);
            }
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
            if (tryWrenchRotate(stack, state, level, pos, player)) {
                return InteractionResult.SUCCESS;
            }
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (player.isShiftKeyDown() && !level.isClientSide() && level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE mbe) {
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.gauge_telemetry",
                            mbe.primaryGaugeValue(), mbe.secondaryGaugeValue(), mbe.progressValue(), mbe.maxProgressValue()));
                    level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.5F);
                    return InteractionResult.SUCCESS;
                }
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
        @Override
        protected boolean hasAnalogOutputSignal(BlockState state) {
            return true;
        }

        @Override
        protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof EngineeringBlockEntities.AbstractEngineeringMachineBE mach) {
                int stat = mach.containerData().get(0);
                int maxStat = Math.max(1, mach.containerData().get(1));
                int progressSig = (int) Math.round((Math.min(stat, maxStat) / (double) maxStat) * 15.0D);
                return Math.max(progressSig, AbstractContainerMenu.getRedstoneSignalFromBlockEntity(be));
            }
            return 0;
        }

    }

    public static final class SteamTurbineBlock extends Block implements EntityBlock {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty RUNNING = BooleanProperty.create("running");
        private static final VoxelShape SHAPE = Block.box(0.5D, 0.0D, 0.5D, 15.5D, 15.5D, 15.5D);

        public SteamTurbineBlock(Properties props) {
            super(props);
            this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(RUNNING, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, RUNNING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(RUNNING, false);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (!state.getValue(RUNNING)) return;
            if (random.nextFloat() < 0.45F) {
                double x = pos.getX() + 0.25D + random.nextDouble() * 0.5D;
                double y = pos.getY() + 0.55D + random.nextDouble() * 0.35D;
                double z = pos.getZ() + 0.25D + random.nextDouble() * 0.5D;
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0.0D, 0.03D, 0.0D);
            }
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
            if (tryWrenchRotate(stack, state, level, pos, player)) {
                return InteractionResult.SUCCESS;
            }
            // Right-click a running Steam Turbine with a Capacitor Cell to recharge it directly!
            if (stack.is(EngineeringItems.CAPACITOR_CELL.get()) && stack.getDamageValue() > 0 && state.getValue(RUNNING)) {
                if (level instanceof ServerLevel sl) {
                    stack.setDamageValue(Math.max(0, stack.getDamageValue() - 4));
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 16, 0.3, 0.25, 0.3, 0.06);
                    sl.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.65F, 1.55F);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (player.isShiftKeyDown() && !level.isClientSide() && level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE mbe) {
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.gauge_telemetry",
                            mbe.primaryGaugeValue(), mbe.secondaryGaugeValue(), mbe.progressValue(), mbe.maxProgressValue()));
                    level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.5F);
                    return InteractionResult.SUCCESS;
                }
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
        @Override
        protected boolean hasAnalogOutputSignal(BlockState state) {
            return true;
        }

        @Override
        protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof EngineeringBlockEntities.AbstractEngineeringMachineBE mach) {
                int stat = mach.containerData().get(0);
                int maxStat = Math.max(1, mach.containerData().get(1));
                int progressSig = (int) Math.round((Math.min(stat, maxStat) / (double) maxStat) * 15.0D);
                return Math.max(progressSig, AbstractContainerMenu.getRedstoneSignalFromBlockEntity(be));
            }
            return 0;
        }

    }

    public static final class OreCrusherBlock extends Block implements EntityBlock {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        private static final VoxelShape SHAPE = Block.box(0.5D, 0.0D, 0.5D, 15.5D, 16.0D, 15.5D);

        public OreCrusherBlock(Properties props) {
            super(props);
            this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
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
            if (tryWrenchRotate(stack, state, level, pos, player)) {
                return InteractionResult.SUCCESS;
            }
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (player.isShiftKeyDown() && !level.isClientSide() && level.getBlockEntity(pos) instanceof AbstractEngineeringMachineBE mbe) {
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.gauge_telemetry",
                            mbe.primaryGaugeValue(), mbe.secondaryGaugeValue(), mbe.progressValue(), mbe.maxProgressValue()));
                    level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.5F);
                    return InteractionResult.SUCCESS;
                }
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
        @Override
        protected boolean hasAnalogOutputSignal(BlockState state) {
            return true;
        }

        @Override
        protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof EngineeringBlockEntities.AbstractEngineeringMachineBE mach) {
                int stat = mach.containerData().get(0);
                int maxStat = Math.max(1, mach.containerData().get(1));
                int progressSig = (int) Math.round((Math.min(stat, maxStat) / (double) maxStat) * 15.0D);
                return Math.max(progressSig, AbstractContainerMenu.getRedstoneSignalFromBlockEntity(be));
            }
            return 0;
        }

    }

    public static final class SteelTrussBlock extends Block {
        public SteelTrussBlock(Properties props) {
            super(props);
        }

        @Override
        public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
            return true;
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
