package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.engineering.EngineeringBlockEntities.AbstractEngineeringMachineBE;
import com.xxsx.earth.engineering.EngineeringBlockEntities.OreCrusherBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamBoilerBlockEntity;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamTurbineBlockEntity;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Industrial machine blocks for Earth: Engineering v0.9.5:
 * - Physical in-world feeding (Water Bucket/Ice/Coal -> Boiler, Copper Coil/Capacitor -> Turbine, Ore -> Crusher)
 * - Strict LIT & heat_level validation on external heat sources (unlit campfires/hearths never yield free heat)
 * - Wrench 90-deg rotate, Sneak+Wrench Flywheel Overdrive (consumes durability), & Sneak+Wrench Steel Truss fast-dismantle
 * - Pressure Gauge color-coded in-world diagnostic particles + Boiler Pressure Bypass Surge + real Steel Truss span analysis
 */
public final class EngineeringBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EarthEngineering.MODID);

    private static final DustParticleOptions DIAG_GREEN = new DustParticleOptions(0x3CD070, 1.0F);
    private static final DustParticleOptions DIAG_AMBER = new DustParticleOptions(0xF5B942, 1.0F);
    private static final DustParticleOptions DIAG_RED   = new DustParticleOptions(0xE84848, 1.0F);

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

    /**
     * Strictly validates LIT & heat_level states so extinguished campfires, idle furnaces,
     * and cold Forge Hearths NEVER provide free heat.
     */
    static double[] queryHeatBelow(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        String id = BuiltInRegistries.BLOCK.getKey(below.getBlock()).toString();

        // 1. Strict LIT gate for vanilla burners (Campfire, Soul Campfire, Furnace, Blast Furnace, Smoker)
        if (below.hasProperty(BlockStateProperties.LIT)) {
            if (!below.getValue(BlockStateProperties.LIT)) {
                return new double[]{0.0, 25.0};
            }
            if (below.is(Blocks.SOUL_CAMPFIRE)) return new double[]{900.0, 720.0};
            if (below.is(Blocks.CAMPFIRE)) return new double[]{560.0, 420.0};
            if (below.is(Blocks.BLAST_FURNACE)) return new double[]{1100.0, 780.0};
            return new double[]{760.0, 620.0};
        }

        // 2. Strict heat_level gate for Earth: Forging Forge Hearth (0 = cold, 1..3 = progressively hotter)
        if (id.contains("forge_hearth")) {
            int heatLevel = readIntProperty(below, "heat_level", 0);
            if (heatLevel <= 0) return new double[]{0.0, 25.0};
            double tempC = switch (heatLevel) {
                case 1 -> 720.0;
                case 2 -> 1020.0;
                default -> 1300.0;
            };
            return new double[]{1200.0 + heatLevel * 220.0, tempC};
        }

        // 3. Always-hot blocks (Lava, Fire, Soul Fire, Magma Block)
        if (below.is(Blocks.LAVA)) return new double[]{1400.0, 1050.0};
        if (below.is(Blocks.SOUL_FIRE)) return new double[]{950.0, 760.0};
        if (below.is(Blocks.FIRE) || below.is(Blocks.MAGMA_BLOCK)) {
            return new double[]{700.0, 620.0};
        }

        // 4. Registered Earth Core heat sources (for non-LIT custom mod blocks)
        var spec = EarthCoreApi.engineering().findHeatSource(id);
        if (spec.isPresent()) {
            return new double[]{spec.get().heatOutputWatts(), spec.get().maxTempCelsius()};
        }
        return new double[]{0.0, 25.0};
    }

    private static int readIntProperty(BlockState state, String propName, int fallback) {
        for (Property<?> p : state.getProperties()) {
            if (p.getName().equals(propName)) {
                Object val = state.getValue(p);
                if (val instanceof Integer i) return i;
            }
        }
        return fallback;
    }

    private static void emitDiagnosticRing(ServerLevel sl, BlockPos pos, DustParticleOptions dust) {
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * 2.0 * i) / 8.0;
            double x = pos.getX() + 0.5 + Math.cos(ang) * 0.42;
            double z = pos.getZ() + 0.5 + Math.sin(ang) * 0.42;
            sl.sendParticles(dust, x, pos.getY() + 1.02, z, 1, 0.02, 0.04, 0.02, 0.0);
        }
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
                    if (!player.isCreative() && stack.getDamageValue() < stack.getMaxDamage() - 1) {
                        stack.setDamageValue(stack.getDamageValue() + 1);
                    }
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

            // Physical in-world Water Bucket pour -> instant +1000 mB & swap to empty bucket
            if (stack.is(Items.WATER_BUCKET) && level.getBlockEntity(pos) instanceof SteamBoilerBlockEntity be) {
                if (be.waterMb() + 1000 <= EngineeringBlockEntities.MAX_BOILER_WATER_MB) {
                    if (level instanceof ServerLevel sl) {
                        be.addWaterMb(1000);
                        if (!player.isCreative()) {
                            player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                        }
                        sl.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7F, 1.1F);
                        sl.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 10, 0.25, 0.12, 0.25, 0.04);
                    }
                    return InteractionResult.SUCCESS;
                }
            }

            // Physical in-world Ice / Packed Ice / Blue Ice / Snow Block top-up
            String heldId = EngineeringBlockEntities.idOf(stack);
            var feedMatch = EngineeringRecipeCatalog.findMatch(MachineKind.STEAM_BOILER, heldId);
            if (feedMatch.isPresent() && !stack.is(Items.WATER_BUCKET)
                    && level.getBlockEntity(pos) instanceof SteamBoilerBlockEntity be) {
                int gain = feedMatch.get().waterMbGain();
                if (be.waterMb() + gain <= EngineeringBlockEntities.MAX_BOILER_WATER_MB) {
                    if (level instanceof ServerLevel sl) {
                        be.addWaterMb(gain);
                        if (!player.isCreative()) stack.shrink(1);
                        sl.playSound(null, pos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.45F, 1.4F);
                        sl.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 8, 0.2, 0.1, 0.2, 0.03);
                    }
                    return InteractionResult.SUCCESS;
                }
            }

            // Physical in-world Coal / Charcoal / Coal Block loading into internal Firebox (SLOT_AUX)
            if (EngineeringMath.fireboxBurnTicks(heldId) > 0 && level.getBlockEntity(pos) instanceof SteamBoilerBlockEntity be) {
                if (!level.isClientSide() && be.tryInsertIntoSlot(EngineeringBlockEntities.SLOT_AUX, stack)) {
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.55F, 0.9F);
                    return InteractionResult.SUCCESS;
                }
            }

            // Pressure Gauge: Sneak+RC = Steam Bypass Surge into adjacent turbines; RC = color-coded diagnostics
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof SteamBoilerBlockEntity be) {
                    if (player.isShiftKeyDown()) {
                        if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.SUCCESS;
                        if (be.steamBar() >= 10.0) {
                            int boosted = be.ventExcessPressure(sl, pos);
                            player.getCooldowns().addCooldown(stack, 160);
                            player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_bypass_surge", boosted));
                        } else {
                            sl.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5F, 0.8F);
                            player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_bypass_low",
                                    String.format("%.1f", be.steamBar())));
                        }
                        return InteractionResult.SUCCESS;
                    }
                    DustParticleOptions color = EngineeringMath.isBoilerOverpressured(be.steamBar()) ? DIAG_RED
                            : (EngineeringMath.isBoilerHighPressureSweetSpot(be.steamBar()) ? DIAG_GREEN
                            : (be.steamBar() >= 1.2 ? DIAG_AMBER : DIAG_RED));
                    emitDiagnosticRing(sl, pos, color);
                    player.sendOverlayMessage(Component.translatable(
                            "message.earth_engineering.boiler_live_status",
                            be.waterMb(), String.format("%.1f", be.steamBar()), (int) be.effectiveTempC()));
                    sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.45F, 1.45F);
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
            if (be instanceof SteamBoilerBlockEntity boiler) {
                int barSig = (int) Math.round(Math.min(18.0, boiler.steamBar()) / 18.0 * 15.0);
                return Math.max(barSig, AbstractContainerMenu.getRedstoneSignalFromBlockEntity(be));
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

            // Direct Capacitor Cell recharge: consumes REAL 300 W from turbine storage!
            if (stack.is(EngineeringItems.CAPACITOR_CELL.get()) && stack.getDamageValue() > 0
                    && level.getBlockEntity(pos) instanceof SteamTurbineBlockEntity be) {
                if (level instanceof ServerLevel sl) {
                    if (be.chargeCapacitorInWorld(stack)) {
                        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 16, 0.3, 0.25, 0.3, 0.06);
                        sl.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.65F, 1.55F);
                    } else {
                        sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.2F);
                        player.sendOverlayMessage(Component.translatable("message.earth_engineering.turbine_low_watts",
                                (int) be.storedWatts(), (int) EngineeringBlockEntities.IN_WORLD_CAPACITOR_CHARGE_WATTS));
                    }
                }
                return InteractionResult.SUCCESS;
            }

            // Direct Copper Coil installation into stator excitation bay (SLOT_AUX)
            if (stack.is(EngineeringItems.COPPER_COIL.get()) && level.getBlockEntity(pos) instanceof SteamTurbineBlockEntity be
                    && be.getItem(EngineeringBlockEntities.SLOT_AUX).isEmpty()) {
                if (!level.isClientSide() && be.tryInsertIntoSlot(EngineeringBlockEntities.SLOT_AUX, stack)) {
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.65F, 1.25F);
                    return InteractionResult.SUCCESS;
                }
            }

            // Pressure Gauge diagnostic ring + human-readable telemetry
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof SteamTurbineBlockEntity be) {
                    DustParticleOptions color = be.rpm() > 300.0 ? DIAG_GREEN
                            : (be.rpm() > 50.0 || be.storedWatts() >= 300.0 ? DIAG_AMBER : DIAG_RED);
                    emitDiagnosticRing(sl, pos, color);
                    player.sendOverlayMessage(Component.translatable(
                            "message.earth_engineering.turbine_running",
                            String.format("%.0f", be.rpm()),
                            String.format("%.0f", be.storedWatts()),
                            be.connectedBoilers()));
                    sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.45F, 1.45F);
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
            if (be instanceof SteamTurbineBlockEntity turbine) {
                int wattSig = (int) Math.round(Math.min(1.0, turbine.storedWatts() / EngineeringBlockEntities.MAX_TURBINE_WATTS) * 15.0);
                return Math.max(wattSig, AbstractContainerMenu.getRedstoneSignalFromBlockEntity(be));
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

            // Physical in-world Ore/Stone feeding directly into Crusher jaws (SLOT_PRIMARY)
            String heldId = EngineeringBlockEntities.idOf(stack);
            if (EngineeringRecipeCatalog.acceptsSlot(MachineKind.ORE_CRUSHER, EngineeringBlockEntities.SLOT_PRIMARY, heldId)
                    && level.getBlockEntity(pos) instanceof OreCrusherBlockEntity be) {
                if (!level.isClientSide() && be.tryInsertIntoSlot(EngineeringBlockEntities.SLOT_PRIMARY, stack)) {
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.55F, 1.15F);
                    if (level instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 5, 0.18, 0.08, 0.18, 0.02);
                    }
                    return InteractionResult.SUCCESS;
                }
            }

            // Physical Capacitor Cell drop into power bay when empty
            if (stack.is(EngineeringItems.CAPACITOR_CELL.get()) && level.getBlockEntity(pos) instanceof OreCrusherBlockEntity be
                    && be.getItem(EngineeringBlockEntities.SLOT_AUX).isEmpty()) {
                if (!level.isClientSide()) {
                    be.setItem(EngineeringBlockEntities.SLOT_AUX, stack.copyWithCount(1));
                    if (!player.isCreative()) stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.55F, 1.35F);
                }
                return InteractionResult.SUCCESS;
            }

            // Pressure Gauge diagnostic ring + human-readable power & yield status
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof OreCrusherBlockEntity be) {
                    int mode = be.auxFlagValue();
                    DustParticleOptions color = mode >= 2 ? DIAG_GREEN : (mode == 1 ? DIAG_AMBER : DIAG_RED);
                    emitDiagnosticRing(sl, pos, color);
                    int pct = (be.progressTicks() * 100) / Math.max(1, be.maxProgressValue());
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_status",
                            be.storedEnergy(), EngineeringBlockEntities.MAX_CRUSHER_EOU,
                            EngineeringMath.crushingYield(mode >= 2), pct));
                    sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.45F, 1.45F);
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
            if (be instanceof OreCrusherBlockEntity crusher) {
                int progressSig = (int) Math.round((Math.min(crusher.progressTicks(), crusher.maxProgressValue())
                        / (double) crusher.maxProgressValue()) * 15.0D);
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
            // 1. Sneak + Wrench: Instant industrial fast-dismantle directly into player inventory!
            if (stack.is(EngineeringItems.ENGINEER_WRENCH.get()) && player.isShiftKeyDown()) {
                if (level instanceof ServerLevel sl) {
                    level.removeBlock(pos, false);
                    ItemStack drop = new ItemStack(EngineeringItems.STEEL_TRUSS_ITEM.get());
                    if (!player.isCreative()) {
                        if (!player.getInventory().add(drop)) {
                            player.drop(drop, false);
                        }
                    }
                    sl.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.65F, 1.55F);
                    sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.25, 0.25, 0.25, 0.04);
                }
                return InteractionResult.SUCCESS;
            }

            // 2. Right-Click with Steel Truss: Smooth scaffolding beam extension up to 6 blocks along clicked axis
            if (stack.is(EngineeringItems.STEEL_TRUSS_ITEM.get()) && !player.isShiftKeyDown()) {
                Direction dir = hit.getDirection().getOpposite();
                if (hit.getDirection() == Direction.UP || hit.getDirection() == Direction.DOWN) {
                    dir = Direction.UP;
                }
                BlockPos target = pos.relative(dir);
                for (int step = 0; step < 6; step++) {
                    if (level.getBlockState(target).canBeReplaced()) {
                        if (!level.isClientSide()) {
                            level.setBlock(target, this.defaultBlockState(), Block.UPDATE_ALL);
                            if (!player.isCreative()) stack.shrink(1);
                            level.playSound(null, target, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.75F, 1.15F);
                        }
                        return InteractionResult.SUCCESS;
                    }
                    if (!level.getBlockState(target).is(STEEL_TRUSS.get())) break;
                    target = target.relative(dir);
                }
            }

            // 3. Pressure Gauge: REAL structural span analysis (BFS connected trusses vs genuinely unsupported air-span blocks)
            if (stack.is(EngineeringItems.PRESSURE_GAUGE.get())) {
                if (level instanceof ServerLevel sl) {
                    Set<BlockPos> visited = new HashSet<>();
                    Queue<BlockPos> queue = new ArrayDeque<>();
                    visited.add(pos);
                    queue.add(pos);
                    int unsupported = 0;
                    while (!queue.isEmpty() && visited.size() < 24) {
                        BlockPos cur = queue.poll();
                        BlockState below = level.getBlockState(cur.below());
                        if (below.isAir() || below.canBeReplaced()) {
                            unsupported++;
                        }
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            BlockPos next = cur.relative(d);
                            if (!visited.contains(next) && level.getBlockState(next).is(STEEL_TRUSS.get())) {
                                visited.add(next);
                                queue.add(next);
                            }
                        }
                    }
                    int connected = visited.size();
                    double sf = EngineeringMath.trussSafetyFactor(unsupported, connected);
                    DustParticleOptions color = sf >= 2.0 ? DIAG_GREEN : (sf >= 1.0 ? DIAG_AMBER : DIAG_RED);
                    for (BlockPos p : visited) {
                        sl.sendParticles(color, p.getX() + 0.5, p.getY() + 1.02, p.getZ() + 0.5, 2, 0.15, 0.05, 0.15, 0.0);
                    }
                    sl.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.45F, 1.4F);
                    player.sendOverlayMessage(Component.translatable(
                            "message.earth_engineering.truss_inspect", connected, unsupported, String.format("%.2f", sf)));
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
    }
}
