package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Persistent ticking BlockEntities for Earth: Engineering v0.2.0.
 */
public final class EngineeringBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, EarthEngineering.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SteamBoilerBlockEntity>> STEAM_BOILER_BE =
            BLOCK_ENTITY_TYPES.register("steam_boiler", () -> new BlockEntityType<>(
                    SteamBoilerBlockEntity::new, EngineeringBlocks.STEAM_BOILER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SteamTurbineBlockEntity>> STEAM_TURBINE_BE =
            BLOCK_ENTITY_TYPES.register("steam_turbine", () -> new BlockEntityType<>(
                    SteamTurbineBlockEntity::new, EngineeringBlocks.STEAM_TURBINE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OreCrusherBlockEntity>> ORE_CRUSHER_BE =
            BLOCK_ENTITY_TYPES.register("ore_crusher", () -> new BlockEntityType<>(
                    OreCrusherBlockEntity::new, EngineeringBlocks.ORE_CRUSHER.get()));

    public static final int CRUSHER_PROCESS_TICKS = 60;

    private EngineeringBlockEntities() {}

    public static Item crushedDustForRawOre(Item rawOre) {
        if (rawOre == Items.RAW_COPPER) return EngineeringItems.CRUSHED_COPPER_DUST.get();
        if (rawOre == Items.RAW_GOLD) return EngineeringItems.CRUSHED_GOLD_DUST.get();
        return EngineeringItems.CRUSHED_ORE_PACK.get();
    }

    /** Pure thermodynamic boiler tick computation (unit-tested). */
    public static double stepBoilerPressure(double currentBar, int waterMb, double heatCelsius) {
        if (waterMb <= 0 || heatCelsius < 100.0) {
            return Math.max(0.0, currentBar - 0.15);
        }
        double targetBar = EarthCoreApi.engineering().steamPressureBar(heatCelsius);
        if (currentBar < targetBar) {
            return Math.min(targetBar, currentBar + 0.25);
        }
        return Math.max(targetBar, currentBar - 0.05);
    }

    public static final class SteamBoilerBlockEntity extends BlockEntity {
        private int waterMb;
        private double steamBar;

        public SteamBoilerBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_BOILER_BE.get(), pos, state);
        }

        public int waterMb() { return waterMb; }
        public double steamBar() { return steamBar; }

        public boolean addWaterBucket() {
            if (waterMb >= 4000) return false;
            waterMb = Math.min(4000, waterMb + 1000);
            setChanged();
            return true;
        }

        public double drawSteam(double requestedBar) {
            double drawn = Math.min(requestedBar, Math.max(0.0, steamBar - 0.5));
            if (drawn > 0.0) {
                steamBar -= drawn * 0.25;
                setChanged();
            }
            return drawn;
        }

        public static void serverTick(Level level, BlockPos pos, BlockState state, SteamBoilerBlockEntity be) {
            if (level.getGameTime() % 10 != 0) return;
            double[] heat = EngineeringBlocks.queryHeatBelow(level, pos);
            double nextBar = EngineeringMath.stepBoilerPressure(be.steamBar, be.waterMb, heat[1]);
            if (be.waterMb > 0 && heat[1] >= 100.0) {
                be.waterMb = Math.max(0, be.waterMb - 4);
            }
            be.steamBar = nextBar;
            boolean pressurized = be.steamBar >= 1.2;
            if (state.getValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED) != pressurized) {
                level.setBlock(pos, state.setValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED, pressurized), 3);
            }
            if (pressurized && level instanceof ServerLevel sl && level.getGameTime() % 40 == 0) {
                sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 3, 0.15, 0.15, 0.15, 0.02);
            }
            be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("water_mb", waterMb);
            output.putDouble("steam_bar", steamBar);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            waterMb = Math.max(0, input.getIntOr("water_mb", 0));
            steamBar = Math.max(0.0, input.getDoubleOr("steam_bar", 0.0));
        }
    }

    public static final class SteamTurbineBlockEntity extends BlockEntity {
        private double rpm;
        private double storedWatts;

        public SteamTurbineBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_TURBINE_BE.get(), pos, state);
        }

        public double rpm() { return rpm; }
        public double storedWatts() { return storedWatts; }

        public boolean consumeWatts(double amount) {
            if (storedWatts < amount) return false;
            storedWatts -= amount;
            setChanged();
            return true;
        }

        public static void serverTick(Level level, BlockPos pos, BlockState state, SteamTurbineBlockEntity be) {
            if (level.getGameTime() % 10 != 0) return;
            double drawnBar = 0.0;
            for (Direction d : Direction.values()) {
                if (level.getBlockEntity(pos.relative(d)) instanceof SteamBoilerBlockEntity boiler) {
                    drawnBar += boiler.drawSteam(2.5);
                }
            }
            if (drawnBar > 0.2) {
                be.rpm = EngineeringMath.turbineRpm(drawnBar + 1.5);
                double watts = EngineeringMath.electricalWatts(1200.0, 400.0);
                be.storedWatts = Math.min(20000.0, be.storedWatts + watts * 0.25);
            } else {
                be.rpm = Math.max(0.0, be.rpm - 120.0);
            }
            boolean running = be.rpm > 50.0;
            if (state.getValue(EngineeringBlocks.SteamTurbineBlock.RUNNING) != running) {
                level.setBlock(pos, state.setValue(EngineeringBlocks.SteamTurbineBlock.RUNNING, running), 3);
            }
            be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putDouble("rpm", rpm);
            output.putDouble("stored_watts", storedWatts);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            rpm = Math.max(0.0, input.getDoubleOr("rpm", 0.0));
            storedWatts = Math.max(0.0, input.getDoubleOr("stored_watts", 0.0));
        }
    }

    public static final class OreCrusherBlockEntity extends BlockEntity {
        private ItemStack inputStack = ItemStack.EMPTY;
        private ItemStack outputStack = ItemStack.EMPTY;
        private int progressTicks;

        public OreCrusherBlockEntity(BlockPos pos, BlockState state) {
            super(ORE_CRUSHER_BE.get(), pos, state);
        }

        public ItemStack inputStack() { return inputStack; }
        public ItemStack outputStack() { return outputStack; }
        public int progressTicks() { return progressTicks; }

        public boolean insertOre(ItemStack ore) {
            if (!inputStack.isEmpty() || !outputStack.isEmpty()) return false;
            this.inputStack = ore.copyWithCount(1);
            this.progressTicks = 0;
            setChanged();
            return true;
        }

        public ItemStack takeOutput() {
            ItemStack out = this.outputStack;
            this.outputStack = ItemStack.EMPTY;
            setChanged();
            return out;
        }

        public static void serverTick(Level level, BlockPos pos, BlockState state, OreCrusherBlockEntity be) {
            if (be.inputStack.isEmpty() || !be.outputStack.isEmpty()) return;
            boolean powered = level.hasNeighborSignal(pos);
            if (!powered) {
                for (Direction d : Direction.values()) {
                    if (level.getBlockEntity(pos.relative(d)) instanceof SteamTurbineBlockEntity turbine && turbine.consumeWatts(25.0)) {
                        powered = true;
                        break;
                    }
                }
            }
            if (!powered) return;
            be.progressTicks++;
            if (level instanceof ServerLevel sl && be.progressTicks % 15 == 0) {
                sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 4, 0.2, 0.1, 0.2, 0.02);
            }
            if (be.progressTicks >= CRUSHER_PROCESS_TICKS) {
                Item dust = crushedDustForRawOre(be.inputStack.getItem());
                int yield = EngineeringMath.crushingYield(true);
                be.outputStack = new ItemStack(dust, yield);
                be.inputStack = ItemStack.EMPTY;
                be.progressTicks = 0;
                level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.55f, 1.2f);
                be.setChanged();
            }
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("progress_ticks", progressTicks);
            output.storeNullable("input_stack", ItemStack.CODEC, inputStack.isEmpty() ? null : inputStack);
            output.storeNullable("output_stack", ItemStack.CODEC, outputStack.isEmpty() ? null : outputStack);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            progressTicks = Math.max(0, input.getIntOr("progress_ticks", 0));
            inputStack = input.read("input_stack", ItemStack.CODEC).orElse(ItemStack.EMPTY);
            outputStack = input.read("output_stack", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        }
    }
}
