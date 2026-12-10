package com.xxsx.earth.engineering;

import net.minecraft.world.WorldlyContainer;
import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.core.energy.EnergyRegistry;
import com.xxsx.earth.core.energy.EnergyStorage;
import com.xxsx.earth.core.energy.EnergyTransferResult;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.EngineeringRecipe;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Persistent ticking BlockEntities with full Container + MenuProvider + ContainerData support
 * for Steam Boiler, Steam Turbine Dynamo, and Mechanical Ore Crusher.
 */
public final class EngineeringBlockEntities {
    public static final int SLOT_PRIMARY = 0;
    public static final int SLOT_AUX = 1;
    public static final int SLOT_OUT_0 = 2;
    public static final int SLOT_OUT_1 = 3;
    public static final int SLOT_COUNT = 4;
    public static final int DATA_COUNT = 6;

    public static final int STATUS_IDLE = 0;
    public static final int STATUS_RUNNING = 1;
    public static final int STATUS_NEED_HEAT = 2;
    public static final int STATUS_NEED_WATER = 3;
    public static final int STATUS_NEED_STEAM = 4;
    public static final int STATUS_NEED_POWER = 5;
    public static final int STATUS_OUTPUT_FULL = 6;
    public static final int STATUS_PRESSURIZED = 7;

    public static final int CRUSHER_PROCESS_TICKS = 70;
    public static final int MAX_BOILER_WATER_MB = 4000;
    public static final double MAX_TURBINE_WATTS = 20000.0;

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, EarthEngineering.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SteamBoilerBlockEntity>> STEAM_BOILER_BE =
            BLOCK_ENTITY_TYPES.register("steam_boiler", () ->
                    new BlockEntityType<>(SteamBoilerBlockEntity::new, EngineeringBlocks.STEAM_BOILER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SteamTurbineBlockEntity>> STEAM_TURBINE_BE =
            BLOCK_ENTITY_TYPES.register("steam_turbine", () ->
                    new BlockEntityType<>(SteamTurbineBlockEntity::new, EngineeringBlocks.STEAM_TURBINE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OreCrusherBlockEntity>> ORE_CRUSHER_BE =
            BLOCK_ENTITY_TYPES.register("ore_crusher", () ->
                    new BlockEntityType<>(OreCrusherBlockEntity::new, EngineeringBlocks.ORE_CRUSHER.get()));

    private EngineeringBlockEntities() {}

    public static Item crushedDustForRawOre(Item rawOre) {
        if (rawOre == Items.RAW_COPPER) return EngineeringItems.CRUSHED_COPPER_DUST.get();
        if (rawOre == Items.RAW_GOLD) return EngineeringItems.CRUSHED_GOLD_DUST.get();
        return EngineeringItems.CRUSHED_ORE_PACK.get();
    }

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

    public static ItemStack stackForId(String itemId, int count) {
        if (itemId == null || itemId.isEmpty() || count <= 0) return ItemStack.EMPTY;
        Identifier key = Identifier.tryParse(itemId);
        if (key == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.getValue(key);
        if (item == Items.AIR) return ItemStack.EMPTY;
        return new ItemStack(item, count);
    }

    public static String idOf(ItemStack stack) {
        if (stack.isEmpty()) return "";
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public abstract static class AbstractEngineeringMachineBE extends BlockEntity implements WorldlyContainer, MenuProvider {
        private static final int[] SLOTS_INPUT = { SLOT_PRIMARY, SLOT_AUX };
        private static final int[] SLOTS_OUTPUT = { SLOT_OUT_0, SLOT_OUT_1 };

        @Override
        public int[] getSlotsForFace(Direction side) {
            return side == Direction.DOWN ? SLOTS_OUTPUT : SLOTS_INPUT;
        }

        @Override
        public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
            return direction != Direction.DOWN && index < SLOT_OUT_0;
        }

        @Override
        public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
            return direction == Direction.DOWN && index >= SLOT_OUT_0;
        }
        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (level != null && !level.isClientSide()) {
                Containers.dropContents(level, pos, this);
                level.updateNeighbourForOutputSignal(pos, state.getBlock());
            }
            super.preRemoveSideEffects(pos, state);
        }

        public int primaryGaugeValue() { return dataPrimaryGauge; }
        public int secondaryGaugeValue() { return dataSecondaryGauge; }
        public int progressValue() { return dataProgress; }
        public int maxProgressValue() { return Math.max(1, dataMaxProgress); }

        public boolean applyWrenchOverclock() {
            return false;
        }

        protected final MachineKind kind;
        protected final NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);

        protected int dataProgress;
        protected int dataMaxProgress = 100;
        protected int dataStatus = STATUS_IDLE;
        protected int dataPrimaryGauge;
        protected int dataSecondaryGauge;
        protected int dataAuxFlag;

        protected final ContainerData containerData = new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> dataProgress;
                    case 1 -> Math.max(1, dataMaxProgress);
                    case 2 -> dataStatus;
                    case 3 -> dataPrimaryGauge;
                    case 4 -> dataSecondaryGauge;
                    case 5 -> dataAuxFlag;
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                switch (index) {
                    case 0 -> dataProgress = value;
                    case 1 -> dataMaxProgress = Math.max(1, value);
                    case 2 -> dataStatus = value;
                    case 3 -> dataPrimaryGauge = value;
                    case 4 -> dataSecondaryGauge = value;
                    case 5 -> dataAuxFlag = value;
                    default -> {}
                }
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };

        protected AbstractEngineeringMachineBE(BlockEntityType<?> type, BlockPos pos, BlockState state, MachineKind kind) {
            super(type, pos, state);
            this.kind = kind;
            this.dataMaxProgress = kind.defaultTicks();
        }

        public MachineKind kind() {
            return kind;
        }

        public int statusCode() { return dataStatus; }
        public int primaryGauge() { return dataPrimaryGauge; }
        public int secondaryGauge() { return dataSecondaryGauge; }
        public int progress() { return dataProgress; }
        public int maxProgress() { return Math.max(1, dataMaxProgress); }

        public void applyOverclockBurst() {
            this.dataProgress = Math.min(Math.max(1, dataMaxProgress) - 1, this.dataProgress + 35);
            syncToClient();
        }

        public void syncToClient() {
            setChanged();
            if (level instanceof ServerLevel sl) {
                BlockState st = getBlockState();
                sl.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
            }
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            return saveWithoutMetadata(registries);
        }

        @Override
        @Nullable
        public Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        public ContainerData containerData() {
            return containerData;
        }

        protected boolean canFitOutput(int slot, ItemStack incoming) {
            if (incoming.isEmpty()) return true;
            ItemStack existing = items.get(slot);
            if (existing.isEmpty()) return true;
            if (!ItemStack.isSameItemSameComponents(existing, incoming)) return false;
            return existing.getCount() + incoming.getCount() <= Math.min(existing.getMaxStackSize(), getMaxStackSize());
        }

        protected void insertOutput(int slot, ItemStack incoming) {
            if (incoming.isEmpty()) return;
            ItemStack existing = items.get(slot);
            if (existing.isEmpty()) {
                items.set(slot, incoming.copy());
            } else {
                existing.grow(incoming.getCount());
            }
        }

        @Override
        public Component getDisplayName() {
            return Component.translatable(kind.titleKey());
        }

        @Override
        public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
            return new EngineeringMachineMenu(containerId, playerInv, this, containerData);
        }

        @Override
        public int getContainerSize() {
            return SLOT_COUNT;
        }

        @Override
        public boolean isEmpty() {
            for (ItemStack s : items) {
                if (!s.isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return items.get(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack out = ContainerHelper.removeItem(items, slot, amount);
            if (!out.isEmpty()) setChanged();
            return out;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return ContainerHelper.takeItem(items, slot);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            items.set(slot, stack);
            if (stack.getCount() > getMaxStackSize()) {
                stack.setCount(getMaxStackSize());
            }
            syncToClient();
        }

        @Override
        public boolean stillValid(Player player) {
            return Container.stillValidBlockEntity(this, player);
        }

        @Override
        public void clearContent() {
            items.clear();
            setChanged();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            if (slot == SLOT_OUT_0 || slot == SLOT_OUT_1) return false;
            return EngineeringRecipeCatalog.acceptsSlot(kind, slot, idOf(stack));
        }
    }

    public static final class SteamBoilerBlockEntity extends AbstractEngineeringMachineBE {
        private int waterMb;
        private double steamBar;
        private int intakeTicks;

        public SteamBoilerBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_BOILER_BE.get(), pos, state, MachineKind.STEAM_BOILER);
        }

        public int waterMb() { return waterMb; }
        public double steamBar() { return steamBar; }

        public boolean addWaterBucket() {
            if (waterMb >= MAX_BOILER_WATER_MB) return false;
            waterMb = Math.min(MAX_BOILER_WATER_MB, waterMb + 1000);
            setChanged();
            return true;
        }

        @Override
        public boolean applyWrenchOverclock() {
            if (waterMb < 50 || (steamBar < 0.5 && dataAuxFlag <= 0)) return false;
            steamBar = Math.min(20.0, steamBar + 2.5);
            waterMb = Math.max(0, waterMb - 50);
            syncToClient();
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
            boolean dirty = false;

            // 1. Automatic feedwater intake from SLOT_PRIMARY
            ItemStack feed = be.items.get(SLOT_PRIMARY);
            Optional<EngineeringRecipe> intakeOpt = EngineeringRecipeCatalog.findMatch(MachineKind.STEAM_BOILER, idOf(feed));
            if (intakeOpt.isPresent()) {
                EngineeringRecipe r = intakeOpt.get();
                ItemStack bucketOut = r.hasPrimaryOutput() ? stackForId(r.out0Id(), r.out0Count()) : ItemStack.EMPTY;
                if (be.waterMb + r.waterMbGain() <= MAX_BOILER_WATER_MB && be.canFitOutput(SLOT_OUT_0, bucketOut)) {
                    be.intakeTicks++;
                    be.dataMaxProgress = r.processTicks();
                    be.dataProgress = be.intakeTicks;
                    if (be.intakeTicks >= r.processTicks()) {
                        be.intakeTicks = 0;
                        feed.shrink(1);
                        be.waterMb = Math.min(MAX_BOILER_WATER_MB, be.waterMb + r.waterMbGain());
                        if (!bucketOut.isEmpty()) {
                            be.insertOutput(SLOT_OUT_0, bucketOut);
                        }
                        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.5f, 1.1f);
                        dirty = true;
                    }
                } else {
                    be.intakeTicks = 0;
                    be.dataProgress = 0;
                }
            } else {
                be.intakeTicks = 0;
                be.dataProgress = be.waterMb;
                be.dataMaxProgress = MAX_BOILER_WATER_MB;
            }

            // 2. Thermodynamic Rankine boiler step every 10 ticks
            double[] heat = EngineeringBlocks.queryHeatBelow(level, pos);
            double heatC = heat[1];
            if (level.getGameTime() % 10 == 0) {
                double nextBar = EngineeringMath.stepBoilerPressure(be.steamBar, be.waterMb, heatC);
                if (be.waterMb > 0 && heatC >= 100.0) {
                    be.waterMb = Math.max(0, be.waterMb - 4);
                }
                be.steamBar = nextBar;
                boolean pressurized = be.steamBar >= 1.2;
                if (state.hasProperty(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED)
                        && state.getValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED) != pressurized) {
                    level.setBlock(pos, state.setValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED, pressurized), 3);
                }
                if (pressurized && level instanceof ServerLevel sl && level.getGameTime() % 40 == 0) {
                    sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 3, 0.15, 0.15, 0.15, 0.02);
                }
                dirty = true;
            }

            // 3. Sync GUI telemetry
            be.dataPrimaryGauge = (int) Math.round(be.steamBar * 10.0); // tenths of bar
            be.dataSecondaryGauge = (int) Math.round(heatC);
            be.dataAuxFlag = be.waterMb;
            if (be.steamBar >= 1.2) {
                be.dataStatus = STATUS_PRESSURIZED;
            } else if (be.waterMb <= 0) {
                be.dataStatus = STATUS_NEED_WATER;
            } else if (heatC < 100.0) {
                be.dataStatus = STATUS_NEED_HEAT;
            } else {
                be.dataStatus = STATUS_RUNNING;
            }

            if (dirty) be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            ContainerHelper.saveAllItems(output, items);
            output.putInt("water_mb", waterMb);
            output.putDouble("steam_bar", steamBar);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            ContainerHelper.loadAllItems(input, items);
            waterMb = Math.max(0, Math.min(MAX_BOILER_WATER_MB, input.getIntOr("water_mb", 0)));
            steamBar = Math.max(0.0, input.getDoubleOr("steam_bar", 0.0));
        }
    }

    public static final class SteamTurbineBlockEntity extends AbstractEngineeringMachineBE implements EnergyStorage {
        @Override
        public String energyTypeId() { return EnergyRegistry.ELECTRICAL_CHARGE_ID; }

        @Override
        public long stored() { return (long) Math.floor(storedWatts); }

        @Override
        public long capacity() { return (long) MAX_TURBINE_WATTS; }

        @Override
        public boolean canInsert() { return false; }

        @Override
        public boolean canExtract() { return true; }

        @Override
        public long insert(long maxAmount, boolean simulate) { return 0L; }

        @Override
        public long extract(long maxAmount, boolean simulate) {
            long avail = (long) Math.floor(storedWatts);
            long taken = Math.max(0L, Math.min(maxAmount, avail));
            if (!simulate && taken > 0L) {
                storedWatts = Math.max(0.0, storedWatts - taken);
                setChanged();
            }
            return taken;
        }

        @Override
        public boolean applyWrenchOverclock() {
            if (rpm <= 50.0) return false;
            storedWatts = Math.min(MAX_TURBINE_WATTS, storedWatts + 450.0);
            rpm = Math.min(3600.0, rpm + 350.0);
            syncToClient();
            return true;
        }

        private double rpm;
        private double storedWatts;
        private int chargeTicks;

        public SteamTurbineBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_TURBINE_BE.get(), pos, state, MachineKind.STEAM_TURBINE);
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
            boolean dirty = false;

            // 1. Steam draw & turbine generation every 10 ticks
            if (level.getGameTime() % 10 == 0) {
                double drawnBar = 0.0;
                for (Direction d : Direction.values()) {
                    if (level.getBlockEntity(pos.relative(d)) instanceof SteamBoilerBlockEntity boiler) {
                        drawnBar += boiler.drawSteam(2.5);
                    }
                }
                if (drawnBar > 0.2) {
                    be.rpm = EngineeringMath.turbineRpm(drawnBar + 1.5);
                    double watts = EngineeringMath.electricalWatts(1200.0, 400.0);
                    be.storedWatts = Math.min(MAX_TURBINE_WATTS, be.storedWatts + watts * 0.25);
                    if (level instanceof ServerLevel sl && level.getGameTime() % 30 == 0) {
                        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.02);
                    }
                } else {
                    be.rpm = Math.max(0.0, be.rpm - 120.0);
                }
                boolean running = be.rpm > 50.0;
                if (state.hasProperty(EngineeringBlocks.SteamTurbineBlock.RUNNING)
                        && state.getValue(EngineeringBlocks.SteamTurbineBlock.RUNNING) != running) {
                    level.setBlock(pos, state.setValue(EngineeringBlocks.SteamTurbineBlock.RUNNING, running), 3);
                }
                dirty = true;
            }

            // 2. Capacitor Cell recharging in SLOT_PRIMARY -> SLOT_OUT_0
            ItemStack cell = be.items.get(SLOT_PRIMARY);
            boolean charging = false;
            if (cell.is(EngineeringItems.CAPACITOR_CELL.get())) {
                if (cell.getDamageValue() == 0) {
                    // Already full: move to output if open
                    if (be.items.get(SLOT_OUT_0).isEmpty()) {
                        be.items.set(SLOT_OUT_0, cell.copy());
                        be.items.set(SLOT_PRIMARY, ItemStack.EMPTY);
                        be.chargeTicks = 0;
                        dirty = true;
                    } else {
                        be.dataStatus = STATUS_OUTPUT_FULL;
                    }
                } else if (be.storedWatts >= 10.0) {
                    if (be.items.get(SLOT_OUT_0).isEmpty()) {
                        charging = true;
                        be.storedWatts -= 10.0;
                        be.chargeTicks++;
                        be.dataProgress = be.chargeTicks;
                        be.dataMaxProgress = 60;
                        if (be.chargeTicks >= 60) {
                            be.chargeTicks = 0;
                            ItemStack charged = cell.copy();
                            charged.setDamageValue(0);
                            be.items.set(SLOT_PRIMARY, ItemStack.EMPTY);
                            be.items.set(SLOT_OUT_0, charged);
                            level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.6f, 1.3f);
                        }
                        dirty = true;
                    } else {
                        be.dataStatus = STATUS_OUTPUT_FULL;
                    }
                }
            } else {
                be.chargeTicks = 0;
                be.dataProgress = 0;
                be.dataMaxProgress = 60;
            }

            // 2b. Push generated electrical charge into adjacent Earth Core EnergyStorage grid every 5 ticks
            if (be.storedWatts >= 10.0 && level.getGameTime() % 5 == 0) {
                long budget = Math.min(240L, (long) Math.floor(be.storedWatts));
                for (Direction d : Direction.values()) {
                    if (budget <= 0L) break;
                    BlockEntity adj = level.getBlockEntity(pos.relative(d));
                    if (adj instanceof EnergyStorage target && target != be && target.canInsert()
                            && EnergyRegistry.ELECTRICAL_CHARGE_ID.equals(target.energyTypeId())) {
                        EnergyTransferResult tr = EarthCoreApi.energyTransfer().transferDirect(be, target, budget, false);
                        if (tr.allowed() && tr.targetInserted() > 0L) {
                            budget -= tr.targetInserted();
                            dirty = true;
                        }
                    }
                }
            }

            // 3. Sync GUI telemetry
            be.dataPrimaryGauge = (int) Math.round(be.storedWatts);
            be.dataSecondaryGauge = (int) Math.round(be.rpm);
            be.dataAuxFlag = be.rpm > 50.0 ? 1 : 0;
            if (charging) {
                be.dataStatus = STATUS_RUNNING;
            } else if (be.dataStatus != STATUS_OUTPUT_FULL) {
                be.dataStatus = be.rpm > 50.0 ? STATUS_PRESSURIZED : (be.storedWatts >= 100.0 ? STATUS_IDLE : STATUS_NEED_STEAM);
            }

            if (dirty) be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            ContainerHelper.saveAllItems(output, items);
            output.putDouble("rpm", rpm);
            output.putDouble("stored_watts", storedWatts);
            output.putInt("charge_ticks", chargeTicks);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            ContainerHelper.loadAllItems(input, items);
            rpm = Math.max(0.0, input.getDoubleOr("rpm", 0.0));
            storedWatts = Math.max(0.0, Math.min(MAX_TURBINE_WATTS, input.getDoubleOr("stored_watts", 0.0)));
            chargeTicks = Math.max(0, input.getIntOr("charge_ticks", 0));
        }
    }

    public static final class OreCrusherBlockEntity extends AbstractEngineeringMachineBE {
        @Override
        public boolean applyWrenchOverclock() {
            if (items.get(SLOT_PRIMARY).isEmpty() || progressTicks <= 0) return false;
            int maxP = Math.max(20, dataMaxProgress);
            progressTicks = Math.min(maxP - 1, progressTicks + Math.max(15, maxP * 2 / 5));
            dataProgress = progressTicks;
            syncToClient();
            return true;
        }

        private int progressTicks;

        public OreCrusherBlockEntity(BlockPos pos, BlockState state) {
            super(ORE_CRUSHER_BE.get(), pos, state, MachineKind.ORE_CRUSHER);
        }

        public int progressTicks() { return progressTicks; }

        public static void serverTick(Level level, BlockPos pos, BlockState state, OreCrusherBlockEntity be) {
            boolean dirty = false;

            // Detect power mode even when idle so GUI gauge is live
            SteamTurbineBlockEntity adjacentTurbine = null;
            for (Direction d : Direction.values()) {
                if (level.getBlockEntity(pos.relative(d)) instanceof SteamTurbineBlockEntity turbine && turbine.storedWatts() >= 10.0) {
                    adjacentTurbine = turbine;
                    break;
                }
            }
            boolean redstonePower = level.hasNeighborSignal(pos);
            ItemStack aux = be.items.get(SLOT_AUX);
            boolean capacitorPower = aux.is(EngineeringItems.CAPACITOR_CELL.get()) && aux.getDamageValue() < aux.getMaxDamage() - 1;
            boolean wrenchPower = aux.is(EngineeringItems.ENGINEER_WRENCH.get()) && aux.getDamageValue() < aux.getMaxDamage() - 1;

            int powerMode = 0; // 0=none, 1=wrench (2x), 2=turbine/grid (3x), 3=capacitor (3x)
            if (adjacentTurbine != null || redstonePower) {
                powerMode = 2;
            } else if (capacitorPower) {
                powerMode = 3;
            } else if (wrenchPower) {
                powerMode = 1;
            }

            be.dataAuxFlag = powerMode;
            be.dataPrimaryGauge = powerMode >= 2 ? 100 : (powerMode == 1 ? 55 : 0);
            be.dataSecondaryGauge = EngineeringMath.crushingYield(powerMode >= 2);

            ItemStack input = be.items.get(SLOT_PRIMARY);
            Optional<EngineeringRecipe> matchOpt = EngineeringRecipeCatalog.findMatch(MachineKind.ORE_CRUSHER, idOf(input));
            if (matchOpt.isEmpty()) {
                be.dataStatus = STATUS_IDLE;
                if (be.progressTicks != 0) {
                    be.progressTicks = 0;
                    be.dataProgress = 0;
                    dirty = true;
                }
                if (dirty) be.setChanged();
                return;
            }

            if (powerMode == 0) {
                be.dataStatus = STATUS_NEED_POWER;
                if (be.progressTicks > 0) {
                    be.progressTicks = Math.max(0, be.progressTicks - 2);
                    be.dataProgress = be.progressTicks;
                    dirty = true;
                }
                if (dirty) be.setChanged();
                return;
            }

            EngineeringRecipe recipe = matchOpt.get();
            int out0Count = recipe.isOreYieldScaled()
                    ? EngineeringMath.crushingYield(powerMode >= 2)
                    : recipe.out0Count();
            ItemStack out0 = stackForId(recipe.out0Id(), out0Count);
            ItemStack out1 = recipe.hasSecondaryOutput() ? stackForId(recipe.out1Id(), recipe.out1Count()) : ItemStack.EMPTY;

            if (!be.canFitOutput(SLOT_OUT_0, out0) || (!out1.isEmpty() && !be.canFitOutput(SLOT_OUT_1, out1))) {
                be.dataStatus = STATUS_OUTPUT_FULL;
                return;
            }

            // Consume turbine power per tick if driven by turbine
            if (adjacentTurbine != null) {
                adjacentTurbine.consumeWatts(8.0);
            }

            be.dataMaxProgress = powerMode >= 2 ? recipe.processTicks() : recipe.processTicks() + 20;
            be.progressTicks++;
            be.dataProgress = be.progressTicks;
            be.dataStatus = STATUS_RUNNING;
            dirty = true;

            if (level instanceof ServerLevel sl && be.progressTicks % 15 == 0) {
                sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 4, 0.2, 0.1, 0.2, 0.02);
            }

            if (be.progressTicks >= be.dataMaxProgress) {
                be.progressTicks = 0;
                be.dataProgress = 0;
                input.shrink(1);
                if (powerMode == 3 && capacitorPower) {
                    aux.setDamageValue(Math.min(aux.getMaxDamage() - 1, aux.getDamageValue() + 1));
                } else if (powerMode == 1 && wrenchPower) {
                    aux.setDamageValue(Math.min(aux.getMaxDamage() - 1, aux.getDamageValue() + 1));
                }
                be.insertOutput(SLOT_OUT_0, out0);
                if (!out1.isEmpty()) {
                    be.insertOutput(SLOT_OUT_1, out1);
                }
                level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.55f, 1.2f);
            }

            if (dirty) be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            ContainerHelper.saveAllItems(output, items);
            output.putInt("progress_ticks", progressTicks);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            ContainerHelper.loadAllItems(input, items);
            progressTicks = Math.max(0, input.getIntOr("progress_ticks", 0));
        }
    }
}
