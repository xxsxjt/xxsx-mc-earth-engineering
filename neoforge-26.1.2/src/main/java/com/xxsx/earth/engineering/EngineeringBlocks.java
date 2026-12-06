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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
            () -> BlockBehaviour.Properties.of().strength(4.2f, 8.0f).sound(SoundType.ANVIL).requiresCorrectToolForDrops());

    public static final DeferredBlock<Block> STEEL_TRUSS = BLOCKS.registerBlock(
            "steel_truss", SteelTrussBlock::new,
            () -> BlockBehaviour.Properties.of().strength(3.5f, 9.0f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops());

    private EngineeringBlocks() {}

    static double[] queryHeatBelow(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        String id = BuiltInRegistries.BLOCK.getKey(below.getBlock()).toString();
        var spec = EarthCoreApi.engineering().findHeatSource(id);
        if (spec.isPresent()) {
            return new double[]{spec.get().heatOutputWatts(), spec.get().maxTempCelsius()};
        }
        if (below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE) || below.is(Blocks.CAMPFIRE)) return new double[]{900.0, 520.0};
        if (below.is(Blocks.MAGMA_BLOCK) || below.is(Blocks.LAVA)) return new double[]{1800.0, 950.0};
        if (id.contains("forge_hearth")) return new double[]{2400.0, 1250.0};
        return new double[]{0.0, 20.0};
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
            return new EngineeringBlockEntities.SteamBoilerBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.STEAM_BOILER_BE.get()
                    ? (lvl, p, st, be) -> EngineeringBlockEntities.SteamBoilerBlockEntity.serverTick(
                            lvl, p, st, (EngineeringBlockEntities.SteamBoilerBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof EngineeringBlockEntities.SteamBoilerBlockEntity be)) return InteractionResult.PASS;
            if (stack.is(Items.WATER_BUCKET)) {
                if (be.addWaterBucket()) {
                    if (!player.isCreative()) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                    playFx(level, pos, SoundEvents.BUCKET_EMPTY, ParticleTypes.SPLASH);
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_water_added", be.waterMb()));
                    return InteractionResult.SUCCESS;
                }
            }
            double[] heat = queryHeatBelow(level, pos);
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.boiler_live_status",
                    be.waterMb(), String.format("%.1f", be.steamBar()), (int) heat[1]));
            return InteractionResult.CONSUME;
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
            return new EngineeringBlockEntities.SteamTurbineBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.STEAM_TURBINE_BE.get()
                    ? (lvl, p, st, be) -> EngineeringBlockEntities.SteamTurbineBlockEntity.serverTick(
                            lvl, p, st, (EngineeringBlockEntities.SteamTurbineBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof EngineeringBlockEntities.SteamTurbineBlockEntity be)) return InteractionResult.PASS;
            if (stack.is(EngineeringItems.CAPACITOR_CELL.get()) && be.consumeWatts(500.0)) {
                stack.setDamageValue(0);
                playFx(level, pos, SoundEvents.BEACON_POWER_SELECT, ParticleTypes.ELECTRIC_SPARK);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.capacitor_charged", (int) be.storedWatts()));
                return InteractionResult.SUCCESS;
            }
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.turbine_running", (int) be.rpm(), (int) be.storedWatts()));
            return InteractionResult.SUCCESS;
        }
    }

    public static final class OreCrusherBlock extends Block implements EntityBlock {
        public OreCrusherBlock(Properties props) { super(props); }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new EngineeringBlockEntities.OreCrusherBlockEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return type == EngineeringBlockEntities.ORE_CRUSHER_BE.get()
                    ? (lvl, p, st, be) -> EngineeringBlockEntities.OreCrusherBlockEntity.serverTick(
                            lvl, p, st, (EngineeringBlockEntities.OreCrusherBlockEntity) be)
                    : null;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof EngineeringBlockEntities.OreCrusherBlockEntity be)) return InteractionResult.PASS;
            if (!be.outputStack().isEmpty()) {
                ItemStack out = be.takeOutput();
                giveOrDrop(player, out);
                playFx(level, pos, SoundEvents.ITEM_PICKUP, ParticleTypes.HAPPY_VILLAGER);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.crushed_collected", out.getCount()));
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.RAW_IRON) || stack.is(Items.RAW_COPPER) || stack.is(Items.RAW_GOLD)) {
                boolean manualWrench = player.getOffhandItem().is(EngineeringItems.ENGINEER_WRENCH.get());
                if (manualWrench) {
                    Item dust = EngineeringBlockEntities.crushedDustForRawOre(stack.getItem());
                    stack.shrink(1);
                    giveOrDrop(player, new ItemStack(dust, 1));
                    playFx(level, pos, SoundEvents.ANVIL_LAND, ParticleTypes.CRIT);
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.crushed_ore", 1));
                    return InteractionResult.SUCCESS;
                }
                if (be.insertOre(stack)) {
                    if (!player.isCreative()) stack.shrink(1);
                    playFx(level, pos, SoundEvents.PISTON_EXTEND, ParticleTypes.CRIT);
                    player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_started"));
                    return InteractionResult.SUCCESS;
                }
            }
            if (stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE)) {
                stack.shrink(1);
                giveOrDrop(player, new ItemStack(Items.GRAVEL, 1));
                giveOrDrop(player, new ItemStack(Items.SAND, 1));
                playFx(level, pos, SoundEvents.STONE_BREAK, ParticleTypes.SMOKE);
                player.sendOverlayMessage(Component.translatable("message.earth_engineering.crushed_stone"));
                return InteractionResult.SUCCESS;
            }
            int pct = (be.progressTicks() * 100) / EngineeringBlockEntities.CRUSHER_PROCESS_TICKS;
            player.sendOverlayMessage(Component.translatable("message.earth_engineering.crusher_status", pct));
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
