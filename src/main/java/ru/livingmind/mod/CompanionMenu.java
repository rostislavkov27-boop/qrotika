package ru.livingmind.mod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/** Окно компаньона: 4 ячейки брони, 36 его ячеек и инвентарь игрока. */
public final class CompanionMenu extends AbstractContainerMenu {
    private final CompanionEntity companion;
    private final ContainerData data;
    private final Player player;
    private int clock;
    /** Только на клиенте: ячейки видны на вкладке «Вещи». */
    public boolean showSlots;

    /** Клиентская сторона. */
    public CompanionMenu(int id, Inventory inventory, FriendlyByteBuf buf) {
        this(id, inventory, find(inventory, buf.readVarInt()), new SimpleContainer(36), new SimpleContainer(4),
                new SimpleContainerData(1));
    }

    /** Серверная сторона. */
    CompanionMenu(int id, Inventory inventory, CompanionEntity c) {
        this(id, inventory, c, c.inventory, new ArmorContainer(c), new ContainerData() {
            @Override public int get(int i) { return c.hunger; }
            @Override public void set(int i, int value) { }
            @Override public int getCount() { return 1; }
        });
        c.viewer = inventory.player;
        c.actions.halt();
    }

    private CompanionMenu(int id, Inventory inventory, CompanionEntity companion, Container items, Container armor,
                          ContainerData data) {
        super(LivingMindMod.MENU.get(), id);
        this.companion = companion;
        this.data = data;
        this.player = inventory.player;
        for (int i = 0; i < 4; i++) addSlot(armorSlot(armor, i, 8, 36 + i * 18));
        for (int i = 0; i < 36; i++) addSlot(tabSlot(items, i, 26 + i % 9 * 18, 36 + i / 9 * 18));
        for (int i = 0; i < 27; i++) addSlot(tabSlot(inventory, i + 9, 26 + i % 9 * 18, 124 + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(tabSlot(inventory, i, 26 + i * 18, 182));
        addDataSlots(data);
    }

    private static CompanionEntity find(Inventory inventory, int entityId) {
        return inventory.player.level().getEntity(entityId) instanceof CompanionEntity c ? c : null;
    }

    private Slot tabSlot(Container c, int index, int x, int y) {
        return new Slot(c, index, x, y) {
            @Override public boolean isActive() { return showSlots; }
        };
    }

    private Slot armorSlot(Container c, int index, int x, int y) {
        EquipmentSlot wanted = ArmorContainer.SLOTS[index];
        return new Slot(c, index, x, y) {
            @Override public boolean isActive() { return showSlots; }
            @Override public int getMaxStackSize() { return 1; }
            @Override public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == wanted;
            }
        };
    }

    public CompanionEntity companion() { return companion; }

    public int hunger() { return data.get(0); }

    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved;
        if (index < 40) moved = moveItemStackTo(stack, 40, 76, true);
        else moved = stack.getItem() instanceof ArmorItem && moveItemStackTo(stack, 0, 4, false)
                || moveItemStackTo(stack, 4, 40, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player who) {
        return companion != null && companion.isAlive() && companion.level() == who.level();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (player instanceof ServerPlayer server && companion != null && clock++ % 20 == 0)
            Net.sendPanel(server, containerId, companion.mind().panel(Sense.look(companion)));
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        if (companion != null && !who.level().isClientSide) companion.viewer = null;
    }
}
