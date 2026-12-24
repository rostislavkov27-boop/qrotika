package ru.livingmind.mod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** Инвентарь и физиология: подбор предметов, голод, лечение. */
final class Body {
    static final List<String> IDS = List.of("log", "planks", "stick", "table", "cobble", "coal", "wood_pickaxe",
            "stone_pickaxe", "stone_sword", "door", "fence", "torch", "chest", "food", "furnace", "raw_iron", "iron_ingot",
            "iron_pickaxe", "iron_sword", "iron_chestplate", "iron_leggings", "iron_helmet", "iron_boots",
            "hoe", "wheat", "seeds", "bread", "raw_meat", "cooked_meat");

    private final CompanionEntity me;

    Body(CompanionEntity me) { this.me = me; }

    static boolean matches(String id, ItemStack s) {
        if (s.isEmpty()) return false;
        return switch (id) {
            case "log" -> s.is(ItemTags.LOGS);
            case "planks" -> s.is(ItemTags.PLANKS);
            case "stick" -> s.is(Items.STICK);
            case "table" -> s.is(Items.CRAFTING_TABLE);
            case "cobble" -> s.is(Items.COBBLESTONE);
            case "coal" -> s.is(ItemTags.COALS);
            case "wood_pickaxe" -> s.is(Items.WOODEN_PICKAXE);
            case "stone_pickaxe" -> s.is(Items.STONE_PICKAXE);
            case "stone_sword" -> s.is(Items.STONE_SWORD);
            case "door" -> s.is(ItemTags.WOODEN_DOORS);
            case "fence" -> s.is(ItemTags.WOODEN_FENCES);
            case "torch" -> s.is(Items.TORCH);
            case "chest" -> s.is(Items.CHEST);
            case "food" -> safeFood(s);
            case "furnace" -> s.is(Items.FURNACE);
            case "raw_iron" -> s.is(Items.RAW_IRON);
            case "iron_ingot" -> s.is(Items.IRON_INGOT);
            // Подаренные игроком инструменты получше тоже годятся
            case "iron_pickaxe" -> s.is(Items.IRON_PICKAXE) || s.is(Items.DIAMOND_PICKAXE) || s.is(Items.NETHERITE_PICKAXE);
            case "iron_sword" -> s.is(Items.IRON_SWORD) || s.is(Items.DIAMOND_SWORD) || s.is(Items.NETHERITE_SWORD);
            case "iron_chestplate" -> s.is(Items.IRON_CHESTPLATE);
            case "iron_leggings" -> s.is(Items.IRON_LEGGINGS);
            case "iron_helmet" -> s.is(Items.IRON_HELMET);
            case "iron_boots" -> s.is(Items.IRON_BOOTS);
            case "hoe" -> s.getItem() instanceof HoeItem;
            case "wheat" -> s.is(Items.WHEAT);
            case "seeds" -> s.is(Items.WHEAT_SEEDS);
            case "bread" -> s.is(Items.BREAD);
            case "raw_meat" -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.MUTTON) || s.is(Items.RABBIT);
            case "cooked_meat" -> s.is(Items.COOKED_BEEF) || s.is(Items.COOKED_PORKCHOP) || s.is(Items.COOKED_MUTTON)
                    || s.is(Items.COOKED_RABBIT);
            default -> false;
        };
    }

    private static boolean safeFood(ItemStack s) {
        if (!s.isEdible()) return false;
        FoodProperties food = s.getFoodProperties(null);
        return food != null && food.getEffects().isEmpty();
    }

    ItemStack find(String id) {
        for (int i = 0; i < me.inventory.getContainerSize(); i++)
            if (matches(id, me.inventory.getItem(i))) return me.inventory.getItem(i);
        return ItemStack.EMPTY;
    }

    int count(String id) {
        int n = 0;
        for (int i = 0; i < me.inventory.getContainerSize(); i++)
            if (matches(id, me.inventory.getItem(i))) n += me.inventory.getItem(i).getCount();
        return n;
    }

    void remove(String id, int n) {
        for (int i = 0; i < me.inventory.getContainerSize() && n > 0; i++) {
            ItemStack s = me.inventory.getItem(i);
            if (!matches(id, s)) continue;
            int take = Math.min(n, s.getCount());
            s.shrink(take);
            n -= take;
        }
        me.inventory.setChanged();
    }

    void give(ItemStack stack) {
        ItemStack rest = me.inventory.addItem(stack);
        if (!rest.isEmpty()) me.spawnAtLocation(rest);
    }

    /** dubовые доски -> дубовая дверь и т. п.; для неизвестного дерева берём дуб. */
    static Item variant(Item base, String from, String to) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(base);
        String path = key == null ? "" : key.getPath();
        if (path.endsWith(from)) {
            ResourceLocation wanted = new ResourceLocation("minecraft", path.substring(0, path.length() - from.length()) + to);
            if (ForgeRegistries.ITEMS.containsKey(wanted)) return ForgeRegistries.ITEMS.getValue(wanted);
        }
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", "oak" + to));
    }

    /** Надевает лучшую броню из инвентаря. */
    private void wearArmor() {
        for (int i = 0; i < me.inventory.getContainerSize(); i++) {
            ItemStack stack = me.inventory.getItem(i);
            if (!(stack.getItem() instanceof ArmorItem armor)) continue;
            EquipmentSlot slot = armor.getEquipmentSlot();
            ItemStack worn = me.getItemBySlot(slot);
            if (!worn.isEmpty() && !(worn.getItem() instanceof ArmorItem old && old.getDefense() < armor.getDefense())) continue;
            me.setItemSlot(slot, stack.split(1));
            if (!worn.isEmpty()) give(worn);
        }
    }

    void tick() {
        if (me.tickCount % 5 == 0)
            for (ItemEntity e : me.level().getEntitiesOfClass(ItemEntity.class, me.getBoundingBox().inflate(1.5, 1, 1.5))) {
                if (e.hasPickUpDelay() || !e.isAlive()) continue;
                ItemStack rest = me.inventory.addItem(e.getItem().copy());
                if (rest.isEmpty()) e.discard();
                else e.setItem(rest);
            }
        if (me.tickCount % 20 == 0 && me.viewer == null) wearArmor();
        if (me.tickCount % 900 == 0 && me.hunger > 0) me.hunger--;
        if (me.tickCount % 80 == 0) {
            if (me.hunger >= 18 && me.getHealth() < me.getMaxHealth()) me.heal(1);
            if (me.hunger == 0 && me.getHealth() > 1) me.hurt(me.damageSources().starve(), 1);
        }
    }
}
