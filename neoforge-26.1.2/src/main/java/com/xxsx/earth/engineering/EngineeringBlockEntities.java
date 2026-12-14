package com.xxsx.earth.engineering;

import com.xxsx.earth.core.api.v1.EarthCoreApi;
import com.xxsx.earth.core.energy.EnergyRegistry;
import com.xxsx.earth.core.energy.EnergyStorage;
import com.xxsx.earth.core.energy.EnergyTransferResult;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.EngineeringRecipe;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

/**
 * Real industrial machine BlockEntities for Earth: Engineering v0.9.5:
 * - SteamBoilerBlockEntity: strict LIT/heat_level external heat + internal Coal/Charcoal firebox + 12-17.4 bar sweet-spot + safety relief valve & turbine bypass surge
 * - SteamTurbineBlockEntity: EnergyStorage (20,000 EOU) with proportional Rankine steam-to-watts output, multi-boiler draw, Copper Coil stator boost (+35%), and real-watt capacitor charging
 * - OreCrusherBlockEntity: EnergyStorage (2,400 EOU) accepting Turbine & EOU Grid power (3x yield, zero redstone-torch exploit), Capacitor Cell (3x portable), or Engineer's Wrench (2x manual)
 */
public final class EngineeringBlockEntities {
    public static final int SLOT_PRIMARY = 0;
    public static final int SLOT_AUX = 1;
    public static final int SLOT_OUT_0 = 2;
    public static final int SLOT_OUT_1 = 3;
    public static final int SLOT_COUNT = 4;
    public static final int DATA_COUNT = 8;

    public static final int STATUS_IDLE = 0;
    public static final int STATUS_RUNNING = 1;
    public static final int STATUS_PRESSURIZED = 2;
    public static final int STATUS_NEED_HEAT = 3;
    public static final int STATUS_NEED_WATER = 4;
    public static final int STATUS_NEED_STEAM = 5;
    public static final int STATUS_NEED_POWER = 6;
    public static final int STATUS_OUTPUT_FULL = 7;

    public static final int MAX_BOILER_WATER_MB = 4000;
    public static final double MAX_TURBINE_WATTS = 20000.0;
    public static final long MAX_CRUSHER_EOU = 2400L;
    public static final int CRUSHER_PROCESS_TICKS = 70;
    public static final double IN_WORLD_CAPACITOR_CHARGE_WATTS = 300.0;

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
        return EngineeringMath.stepBoilerPressure(currentBar, waterMb, heatCelsius);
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
        private static final int[] SLOTS_TOP = { SLOT_PRIMARY };
        private static final int[] SLOTS_SIDE = { SLOT_PRIMARY, SLOT_AUX };
        private static final int[] SLOTS_OUTPUT = { SLOT_OUT_0, SLOT_OUT_1 };

        @Override
        public int[] getSlotsForFace(Direction side) {
            if (side == Direction.DOWN) return SLOTS_OUTPUT;
            if (side == Direction.UP) return SLOTS_TOP;
            return SLOTS_SIDE;
        }

        @Override
        public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
            if (direction == Direction.DOWN || index >= SLOT_OUT_0) return false;
            return canPlaceItem(index, stack);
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
        public int auxFlagValue() { return dataAuxFlag; }
        public int extraAValue() { return dataExtraA; }
        public int extraBValue() { return dataExtraB; }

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
        protected int dataExtraA;
        protected int dataExtraB;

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
                    case 6 -> dataExtraA;
                    case 7 -> dataExtraB;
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
                    case 6 -> dataExtraA = value;
                    case 7 -> dataExtraB = value;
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

        public boolean tryInsertIntoSlot(int slot, ItemStack incoming) {
            if (incoming.isEmpty() || !canPlaceItem(slot, incoming)) return false;
            ItemStack existing = items.get(slot);
            if (existing.isEmpty()) {
                items.set(slot, incoming.copyWithCount(1));
                syncToClient();
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, incoming)
                    && existing.getCount() < Math.min(existing.getMaxStackSize(), getMaxStackSize())) {
                existing.grow(1);
                syncToClient();
                return true;
            }
            return false;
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
            if (!out.isEmpty()) syncToClient();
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
            syncToClient();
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
        private int fireboxTicks;
        private int fireboxMaxTicks;
        private double lastEffectiveTempC = 25.0;

        public SteamBoilerBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_BOILER_BE.get(), pos, state, MachineKind.STEAM_BOILER);
        }

        public int waterMb() { return waterMb; }
        public double steamBar() { return steamBar; }
        public int fireboxTicks() { return fireboxTicks; }
        public double effectiveTempC() { return lastEffectiveTempC; }

        public boolean addWaterMb(int amount) {
            if (amount <= 0 || waterMb >= MAX_BOILER_WATER_MB) return false;
            waterMb = Math.min(MAX_BOILER_WATER_MB, waterMb + amount);
            syncToClient();
            return true;
        }

        public boolean addWaterBucket() {
            return addWaterMb(1000);
        }

        /**
         * Safely vents excess boiler pressure (4.0 bar) and redirects that burst into all adjacent Steam Turbines.
         */
        public int ventExcessPressure(ServerLevel sl, BlockPos pos) {
            if (steamBar < 10.0) return 0;
            double vented = Math.min(4.5, steamBar - 6.0);
            steamBar = Math.max(6.0, steamBar - vented);
            int surgedTurbines = 0;
            for (Direction d : Direction.values()) {
                if (sl.getBlockEntity(pos.relative(d)) instanceof SteamTurbineBlockEntity turbine) {
                    turbine.receivePressureBypassSurge(vented * 150.0, vented * 100.0);
                    surgedTurbines++;
                }
            }
            sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5, 18, 0.25, 0.35, 0.25, 0.08);
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.75F, 1.45F);
            dataPrimaryGauge = (int) Math.round(steamBar * 10.0);
            syncToClient();
            return Math.max(1, surgedTurbines);
        }

        @Override
        public boolean applyWrenchOverclock() {
            if (waterMb < 50 || lastEffectiveTempC < 100.0) return false;
            steamBar = Math.min(17.2, steamBar + 2.5);
            waterMb = Math.max(0, waterMb - 50);
            syncToClient();
            return true;
        }

        public double drawSteam(double requestedBar) {
            double multiplier = EngineeringMath.isBoilerHighPressureSweetSpot(steamBar) ? 1.35 : 1.0;
            double drawn = Math.min(requestedBar, Math.max(0.0, steamBar - 0.5));
            if (drawn > 0.0) {
                steamBar = Math.max(0.5, steamBar - drawn * 0.22);
                setChanged();
            }
            return drawn * multiplier;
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

            // 2. Internal firebox fuel combustion (SLOT_AUX)
            if (be.fireboxTicks > 0) {
                be.fireboxTicks--;
                dirty = true;
            } else if (be.waterMb > 0) {
                ItemStack fuel = be.items.get(SLOT_AUX);
                int burn = EngineeringMath.fireboxBurnTicks(idOf(fuel));
                if (burn > 0) {
                    fuel.shrink(1);
                    be.fireboxTicks = burn;
                    be.fireboxMaxTicks = burn;
                    level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.45f, 1.15f);
                    dirty = true;
                }
            }

            // 3. Thermodynamic Rankine boiler step every 10 ticks
            double[] externalHeat = EngineeringBlocks.queryHeatBelow(level, pos);
            double effectiveHeatC = EngineeringMath.boilerEffectiveTemp(externalHeat[1], be.fireboxTicks > 0);
            be.lastEffectiveTempC = effectiveHeatC;

            if (level.getGameTime() % 10 == 0) {
                double nextBar = EngineeringMath.stepBoilerPressure(be.steamBar, be.waterMb, effectiveHeatC);
                if (be.waterMb > 0 && effectiveHeatC >= 100.0) {
                    int evap = effectiveHeatC >= 900.0 ? 6 : 4;
                    be.waterMb = Math.max(0, be.waterMb - evap);
                }
                be.steamBar = nextBar;
                boolean pressurized = be.steamBar >= 1.2;
                if (state.hasProperty(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED)
                        && state.getValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED) != pressurized) {
                    level.setBlock(pos, state.setValue(EngineeringBlocks.SteamBoilerBlock.PRESSURIZED, pressurized), 3);
                }
                if (level instanceof ServerLevel sl) {
                    if (EngineeringMath.isBoilerOverpressured(be.steamBar) && level.getGameTime() % 20 == 0) {
                        // Automatic Safety Relief Valve: audible whistle + steam jet + gentle updraft (never explodes base)
                        be.steamBar = Math.max(16.2, be.steamBar - 0.45);
                        sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5, 10, 0.16, 0.25, 0.16, 0.08);
                        sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45F, 1.75F);
                        AABB ventZone = new AABB(pos.getX(), pos.getY() + 1.0, pos.getZ(), pos.getX() + 1.0, pos.getY() + 2.6, pos.getZ() + 1.0);
                        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, ventZone, LivingEntity::isAlive)) {
                            Vec3 v = e.getDeltaMovement();
                            e.setDeltaMovement(v.x, Math.max(v.y, 0.38), v.z);
                            e.hurtMarked = true;
                        }
                    } else if (pressurized && level.getGameTime() % 40 == 0) {
                        sl.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 3, 0.15, 0.15, 0.15, 0.02);
                    }
                }
                dirty = true;
            }

            // 4. Sync GUI telemetry
            be.dataPrimaryGauge = (int) Math.round(be.steamBar * 10.0); // tenths of bar
            be.dataSecondaryGauge = (int) Math.round(effectiveHeatC);
            be.dataAuxFlag = be.waterMb;
            be.dataExtraA = be.fireboxTicks / 20; // remaining firebox seconds
            be.dataExtraB = EngineeringMath.isBoilerOverpressured(be.steamBar) ? 3
                    : (EngineeringMath.isBoilerHighPressureSweetSpot(be.steamBar) ? 2 : (be.steamBar >= 1.2 ? 1 : 0));

            if (be.steamBar >= 1.2) {
                be.dataStatus = STATUS_PRESSURIZED;
            } else if (be.waterMb <= 0) {
                be.dataStatus = STATUS_NEED_WATER;
            } else if (effectiveHeatC < 100.0) {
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
            output.putInt("firebox_ticks", fireboxTicks);
            output.putInt("firebox_max_ticks", fireboxMaxTicks);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            ContainerHelper.loadAllItems(input, items);
            waterMb = Math.max(0, Math.min(MAX_BOILER_WATER_MB, input.getIntOr("water_mb", 0)));
            steamBar = Math.max(0.0, input.getDoubleOr("steam_bar", 0.0));
            fireboxTicks = Math.max(0, input.getIntOr("firebox_ticks", 0));
            fireboxMaxTicks = Math.max(0, input.getIntOr("firebox_max_ticks", 0));
        }
    }

    public static final class SteamTurbineBlockEntity extends AbstractEngineeringMachineBE implements EnergyStorage {
        private double rpm;
        private double storedWatts;
        private int chargeTicks;
        private int connectedBoilers;

        public SteamTurbineBlockEntity(BlockPos pos, BlockState state) {
            super(STEAM_TURBINE_BE.get(), pos, state, MachineKind.STEAM_TURBINE);
        }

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

        public void receivePressureBypassSurge(double wattsGain, double rpmGain) {
            storedWatts = Math.min(MAX_TURBINE_WATTS, storedWatts + Math.max(0.0, wattsGain));
            rpm = Math.min(3600.0, rpm + Math.max(0.0, rpmGain));
            syncToClient();
        }

        /**
         * Physically charges a handheld Capacitor Cell by consuming REAL stored turbine Watts (300 W per +4 charges).
         */
        public boolean chargeCapacitorInWorld(ItemStack cell) {
            if (!cell.is(EngineeringItems.CAPACITOR_CELL.get()) || cell.getDamageValue() <= 0) return false;
            if (storedWatts < IN_WORLD_CAPACITOR_CHARGE_WATTS) return false;
            storedWatts = Math.max(0.0, storedWatts - IN_WORLD_CAPACITOR_CHARGE_WATTS);
            cell.setDamageValue(Math.max(0, cell.getDamageValue() - 4));
            syncToClient();
            return true;
        }

        public boolean hasExcitationCoil() {
            return items.get(SLOT_AUX).is(EngineeringItems.COPPER_COIL.get());
        }

        public int connectedBoilers() { return connectedBoilers; }

        @Override
        public boolean applyWrenchOverclock() {
            if (rpm <= 50.0) return false;
            storedWatts = Math.min(MAX_TURBINE_WATTS, storedWatts + 450.0);
            rpm = Math.min(3600.0, rpm + 350.0);
            syncToClient();
            return true;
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
            boolean hasCoil = be.hasExcitationCoil();

            // 1. Proportional steam draw & turbine generation every 10 ticks (supports up to 2 boilers!)
            if (level.getGameTime() % 10 == 0) {
                double drawnBar = 0.0;
                double maxTemp = 120.0;
                int activeBoilers = 0;
                for (Direction d : Direction.values()) {
                    if (level.getBlockEntity(pos.relative(d)) instanceof SteamBoilerBlockEntity boiler) {
                        double pulled = boiler.drawSteam(2.5);
                        if (pulled > 0.1) {
                            drawnBar += pulled;
                            maxTemp = Math.max(maxTemp, boiler.effectiveTempC());
                            activeBoilers++;
                            if (activeBoilers >= 2) break;
                        }
                    }
                }
                be.connectedBoilers = activeBoilers;
                if (drawnBar > 0.2) {
                    be.rpm = EngineeringMath.turbineRpm(drawnBar * 2.4 + 1.0);
                    double watts = EngineeringMath.turbineGeneratedWatts(drawnBar, maxTemp, hasCoil);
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

            // 3. Push generated electrical charge into ANY adjacent Earth Core EnergyStorage (cables, crushers, electrolysis)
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

            // 4. Sync GUI telemetry
            be.dataPrimaryGauge = (int) Math.round(be.storedWatts);
            be.dataSecondaryGauge = (int) Math.round(be.rpm);
            be.dataAuxFlag = hasCoil ? 1 : 0;
            be.dataExtraA = be.connectedBoilers;
            be.dataExtraB = (int) MAX_TURBINE_WATTS;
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

    public static final class OreCrusherBlockEntity extends AbstractEngineeringMachineBE implements EnergyStorage {
        private int progressTicks;
        private long storedEnergy;

        public OreCrusherBlockEntity(BlockPos pos, BlockState state) {
            super(ORE_CRUSHER_BE.get(), pos, state, MachineKind.ORE_CRUSHER);
        }

        @Override
        public String energyTypeId() { return EnergyRegistry.ELECTRICAL_CHARGE_ID; }

        @Override
        public long stored() { return storedEnergy; }

        @Override
        public long capacity() { return MAX_CRUSHER_EOU; }

        @Override
        public boolean canInsert() { return true; }

        @Override
        public boolean canExtract() { return false; }

        @Override
        public long insert(long maxAmount, boolean simulate) {
            long room = Math.max(0L, MAX_CRUSHER_EOU - storedEnergy);
            long accepted = Math.max(0L, Math.min(maxAmount, room));
            if (!simulate && accepted > 0L) {
                storedEnergy += accepted;
                setChanged();
            }
            return accepted;
        }

        @Override
        public long extract(long maxAmount, boolean simulate) { return 0L; }

        public long storedEnergy() { return storedEnergy; }

        @Override
        public boolean applyWrenchOverclock() {
            if (items.get(SLOT_PRIMARY).isEmpty() || progressTicks <= 0) return false;
            int maxP = Math.max(20, dataMaxProgress);
            progressTicks = Math.min(maxP - 1, progressTicks + Math.max(15, maxP * 2 / 5));
            dataProgress = progressTicks;
            syncToClient();
            return true;
        }

        public int progressTicks() { return progressTicks; }

        public static void serverTick(Level level, BlockPos pos, BlockState state, OreCrusherBlockEntity be) {
            boolean dirty = false;

            // 1. Pull electrical power into internal EOU buffer from adjacent Steam Turbines or EOU Grid cables/sources
            if (be.storedEnergy < MAX_CRUSHER_EOU && level.getGameTime() % 5 == 0) {
                long need = Math.min(120L, MAX_CRUSHER_EOU - be.storedEnergy);
                for (Direction d : Direction.values()) {
                    if (need <= 0L) break;
                    BlockEntity adj = level.getBlockEntity(pos.relative(d));
                    if (adj instanceof EnergyStorage src && src != be && src.canExtract()
                            && EnergyRegistry.ELECTRICAL_CHARGE_ID.equals(src.energyTypeId())) {
                        EnergyTransferResult tr = EarthCoreApi.energyTransfer().transferDirect(src, be, need, false);
                        if (tr.allowed() && tr.targetInserted() > 0L) {
                            need -= tr.targetInserted();
                            dirty = true;
                        }
                    }
                }
            }

            // 2. Honest 3-tier power evaluation (ZERO redstone-torch free infinite power exploit!)
            boolean gridPower = be.storedEnergy >= 4L;
            ItemStack aux = be.items.get(SLOT_AUX);
            boolean capacitorPower = aux.is(EngineeringItems.CAPACITOR_CELL.get()) && aux.getDamageValue() < aux.getMaxDamage() - 1;
            boolean wrenchPower = aux.is(EngineeringItems.ENGINEER_WRENCH.get()) && aux.getDamageValue() < aux.getMaxDamage() - 1;

            int powerMode = 0; // 0=none, 1=wrench (2x), 2=grid/turbine EOU (3x), 3=capacitor (3x)
            if (gridPower) {
                powerMode = 2;
            } else if (capacitorPower) {
                powerMode = 3;
            } else if (wrenchPower) {
                powerMode = 1;
            }

            be.dataAuxFlag = powerMode;
            be.dataPrimaryGauge = (int) be.storedEnergy;
            be.dataSecondaryGauge = EngineeringMath.crushingYield(powerMode >= 2);
            be.dataExtraA = powerMode == 2 ? 4 : 0; // active EOU/tick draw
            be.dataExtraB = (int) MAX_CRUSHER_EOU;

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
                    ? EngineeringMath.crushingYieldForBase(recipe.out0Count(), powerMode >= 2)
                    : recipe.out0Count();
            ItemStack out0 = stackForId(recipe.out0Id(), out0Count);
            ItemStack out1 = recipe.hasSecondaryOutput() ? stackForId(recipe.out1Id(), recipe.out1Count()) : ItemStack.EMPTY;

            if (!be.canFitOutput(SLOT_OUT_0, out0) || (!out1.isEmpty() && !be.canFitOutput(SLOT_OUT_1, out1))) {
                be.dataStatus = STATUS_OUTPUT_FULL;
                return;
            }

            // Consume real electrical EOU ONLY while actively crushing
            if (powerMode == 2) {
                be.storedEnergy = Math.max(0L, be.storedEnergy - 4L);
                be.dataPrimaryGauge = (int) be.storedEnergy;
            }

            int baseTicks = recipe.processTicks();
            if (powerMode == 2 && be.storedEnergy >= MAX_CRUSHER_EOU / 2) {
                be.dataMaxProgress = Math.max(20, (int) Math.round(baseTicks * 0.85)); // high-voltage grid speed bonus
            } else if (powerMode >= 2) {
                be.dataMaxProgress = baseTicks;
            } else {
                be.dataMaxProgress = baseTicks + 20;
            }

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
                level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.45f, 1.25f);
                be.syncToClient();
            }

            if (dirty) be.setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            ContainerHelper.saveAllItems(output, items);
            output.putInt("progress_ticks", progressTicks);
            output.putLong("stored_energy", storedEnergy);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            ContainerHelper.loadAllItems(input, items);
            progressTicks = Math.max(0, input.getIntOr("progress_ticks", 0));
            storedEnergy = Math.max(0L, Math.min(MAX_CRUSHER_EOU, input.getLongOr("stored_energy", 0L)));
        }
    }
}
