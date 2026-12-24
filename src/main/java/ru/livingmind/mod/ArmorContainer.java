package ru.livingmind.mod;

import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Надетая броня компаньона в виде четырёх ячеек окна. */
final class ArmorContainer implements Container {
    static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private final CompanionEntity me;

    ArmorContainer(CompanionEntity me) { this.me = me; }

    @Override public int getContainerSize() { return SLOTS.length; }

    @Override
    public boolean isEmpty() {
        for (EquipmentSlot slot : SLOTS)
            if (!me.getItemBySlot(slot).isEmpty()) return false;
        return true;
    }

    @Override public ItemStack getItem(int i) { return me.getItemBySlot(SLOTS[i]); }

    @Override
    public ItemStack removeItem(int i, int count) {
        ItemStack worn = getItem(i);
        if (worn.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = worn.split(count);
        if (worn.isEmpty()) me.setItemSlot(SLOTS[i], ItemStack.EMPTY);
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int i) {
        ItemStack worn = getItem(i);
        me.setItemSlot(SLOTS[i], ItemStack.EMPTY);
        return worn;
    }

    @Override public void setItem(int i, ItemStack stack) { me.setItemSlot(SLOTS[i], stack); }
    @Override public void setChanged() { }
    @Override public boolean stillValid(Player player) { return me.isAlive(); }

    @Override
    public void clearContent() {
        for (EquipmentSlot slot : SLOTS) me.setItemSlot(slot, ItemStack.EMPTY);
    }
}
