package com.xxsx.earth.engineering;

import com.xxsx.earth.engineering.EngineeringBlockEntities.AbstractEngineeringMachineBE;
import com.xxsx.earth.engineering.EngineeringBlockEntities.SteamBoilerBlockEntity;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.anti_ad.mc.ipn.api.IPNPlayerSideOnly;

/**
 * Shared 4-slot Vanilla+ AbstractContainerMenu for Steam Boiler, Steam Turbine, and Ore Crusher.
 * Annotated with @IPNPlayerSideOnly (compileOnly ipnApi) so IPN never interferes with machine slots.
 */
@IPNPlayerSideOnly
public final class EngineeringMachineMenu extends AbstractContainerMenu {
    public static final int BTN_VENT = 1;

    private static final int MACHINE_SLOT_COUNT = EngineeringBlockEntities.SLOT_COUNT;
    private static final int PLAYER_INV_START = MACHINE_SLOT_COUNT;
    private static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    private static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final Container container;
    private final ContainerData data;
    private final BlockPos pos;
    private final MachineKind kind;

    public EngineeringMachineMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(containerId, inventory, buf.readBlockPos());
    }

    private EngineeringMachineMenu(int containerId, Inventory inventory, BlockPos pos) {
        this(containerId, inventory, new SimpleContainer(MACHINE_SLOT_COUNT),
                new SimpleContainerData(EngineeringBlockEntities.DATA_COUNT),
                pos, kindFromClientLevel(inventory, pos));
    }

    public EngineeringMachineMenu(int containerId, Inventory inventory, AbstractEngineeringMachineBE machine, ContainerData data) {
        this(containerId, inventory, machine, data, machine.getBlockPos(), machine.kind());
    }

    private EngineeringMachineMenu(int containerId, Inventory inventory, Container container, ContainerData data,
                                   BlockPos pos, MachineKind kind) {
        super(EarthEngineering.ENGINEERING_MACHINE_MENU.get(), containerId);
        checkContainerSize(container, MACHINE_SLOT_COUNT);
        checkContainerDataCount(data, EngineeringBlockEntities.DATA_COUNT);
        this.container = container;
        this.data = data;
        this.pos = pos;
        this.kind = kind;
        this.container.startOpen(inventory.player);

        // Slot 0: Primary input (36, 28)
        this.addSlot(new Slot(container, EngineeringBlockEntities.SLOT_PRIMARY, 36, 28) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return EngineeringRecipeCatalog.acceptsSlot(kind, EngineeringBlockEntities.SLOT_PRIMARY, EngineeringBlockEntities.idOf(stack));
            }
        });

        // Slot 1: Auxiliary slot (36, 52) — Boiler Firebox Fuel | Turbine Copper Coil | Crusher Capacitor/Wrench
        this.addSlot(new Slot(container, EngineeringBlockEntities.SLOT_AUX, 36, 52) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return EngineeringRecipeCatalog.acceptsSlot(kind, EngineeringBlockEntities.SLOT_AUX, EngineeringBlockEntities.idOf(stack));
            }
        });

        // Slot 2 & 3: Output slots (114, 28) & (144, 28)
        this.addSlot(new OutputSlot(container, EngineeringBlockEntities.SLOT_OUT_0, 114, 28));
        this.addSlot(new OutputSlot(container, EngineeringBlockEntities.SLOT_OUT_1, 144, 28));

        // Player inventory (8, 84) + hotbar (8, 142)
        this.addStandardInventorySlots(inventory, 8, 84);
        this.addDataSlots(data);
    }

    private static MachineKind kindFromClientLevel(Inventory inventory, BlockPos pos) {
        if (inventory.player != null && inventory.player.level() != null) {
            Block block = inventory.player.level().getBlockState(pos).getBlock();
            if (block instanceof EngineeringBlocks.SteamTurbineBlock) return MachineKind.STEAM_TURBINE;
            if (block instanceof EngineeringBlocks.OreCrusherBlock) return MachineKind.ORE_CRUSHER;
        }
        return MachineKind.STEAM_BOILER;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BTN_VENT && kind == MachineKind.STEAM_BOILER && player.level() instanceof ServerLevel sl) {
            if (sl.getBlockEntity(pos) instanceof SteamBoilerBlockEntity boiler && boiler.steamBar() >= 10.0) {
                boiler.ventExcessPressure(sl, pos);
                return true;
            }
        }
        return false;
    }

    public MachineKind kind() { return kind; }
    public BlockPos blockPos() { return pos; }
    public int progress() { return data.get(0); }
    public int maxProgress() { return Math.max(1, data.get(1)); }
    public int statusCode() { return data.get(2); }
    public int primaryGauge() { return data.get(3); }
    public int secondaryGauge() { return data.get(4); }
    public int auxFlag() { return data.get(5); }
    public int extraA() { return data.get(6); }
    public int extraB() { return data.get(7); }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < MACHINE_SLOT_COUNT) {
            if (!this.moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true)) {
                return ItemStack.EMPTY;
            }
            slot.onQuickCraft(stack, copy);
        } else {
            String itemId = EngineeringBlockEntities.idOf(stack);
            boolean moved = false;
            if (EngineeringRecipeCatalog.acceptsSlot(kind, EngineeringBlockEntities.SLOT_AUX, itemId)) {
                moved = this.moveItemStackTo(stack, EngineeringBlockEntities.SLOT_AUX, EngineeringBlockEntities.SLOT_AUX + 1, false);
            }
            if (!moved && EngineeringRecipeCatalog.acceptsSlot(kind, EngineeringBlockEntities.SLOT_PRIMARY, itemId)) {
                moved = this.moveItemStackTo(stack, EngineeringBlockEntities.SLOT_PRIMARY, EngineeringBlockEntities.SLOT_PRIMARY + 1, false);
            }
            if (!moved) {
                if (index < PLAYER_INV_END) {
                    if (!this.moveItemStackTo(stack, PLAYER_INV_END, HOTBAR_END, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!this.moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, false)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == copy.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return copy;
    }

    private static final class OutputSlot extends Slot {
        private OutputSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
