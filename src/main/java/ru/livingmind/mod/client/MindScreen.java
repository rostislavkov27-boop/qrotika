package ru.livingmind.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import ru.livingmind.mod.CompanionEntity;
import ru.livingmind.brain.Mind;

import java.util.ArrayList;
import java.util.List;

public class MindScreen extends Screen {
    private static final int TAB_STATE = 0, TAB_INV = 1, TAB_INFO = 2, TAB_MEM = 3;
    private int tab = TAB_STATE;
    private CompanionEntity companion;

    public MindScreen(CompanionEntity companion) {
        super(Component.literal("Эйрон — " + companion.mindName));
        this.companion = companion;
    }

    @Override
    protected void init() {
        clearWidgets();
        int bw = 100, bh = 22;
        int x0 = width / 2 - (bw * 4 + 12) / 2;
        int y = height / 2 - 60;
        String[] names = {"Состояние", "Инвентарь", "Информация", "Память"};
        for (int i = 0; i < 4; i++) {
            final int ti = i;
            Button b = Button.builder(Component.literal(names[i]), btn -> tab = ti)
                    .bounds(x0 + i * (bw + 4), y, bw, bh).build();
            addRenderableWidget(b);
        }
        Button invBtn = Button.builder(Component.literal("Открыть инвентарь"), btn -> {
            Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(companion));
        }).bounds(width / 2 - 100, height / 2 + 100, 200, 20).build();
        addRenderableWidget(invBtn);
        Button closeBtn = Button.builder(Component.literal("Закрыть"), btn -> {
            Minecraft.getInstance().setScreen(null);
        }).bounds(width / 2 - 100, height / 2 + 130, 200, 20).build();
        addRenderableWidget(closeBtn);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 18, 0xFFFFFF);
        drawTabBar(g);
        switch (tab) {
            case TAB_STATE -> drawState(g);
            case TAB_INV -> drawInventory(g);
            case TAB_INFO -> drawInfo(g);
            case TAB_MEM -> drawMemory(g);
        }
        super.render(g, mouseX, mouseY, partial);
    }

    private void drawTabBar(GuiGraphics g) {
        int bw = 100, bh = 22;
        int x0 = width / 2 - (bw * 4 + 12) / 2;
        int y = height / 2 - 60;
        for (int i = 0; i < 4; i++) {
            boolean active = tab == i;
            g.fill(x0 + i * (bw + 4), y, x0 + i * (bw + 4) + bw, y + bh, active ? 0xFF505050 : 0xFF303030);
            g.drawString(font, switch (i) {
                case 0 -> "Состояние";
                case 1 -> "Инвентарь";
                case 2 -> "Информация";
                default -> "Память";
            }, x0 + i * (bw + 4) + 8, y + 6, active ? 0xFFFFFF : 0xAAAAAA);
        }
    }

    private void drawState(GuiGraphics g) {
        int cx = width / 2;
        int cy = height / 2 - 40;
        g.drawString(font, "Здоровье:", cx - 90, cy, 0xFFFFFF);
        drawBar(g, cx - 25, cy, 90, 7, companion.getHealth() / companion.getMaxHealth(), 0xFF4040);
        g.drawString(font, "Голод:", cx - 90, cy + 18, 0xFFFFFF);
        drawBar(g, cx - 25, cy + 18, 90, 7, companion.hunger / 20f, 0xFFBF40);
        int armor = 0;
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (!companion.getItemBySlot(s).isEmpty()) armor += 2;
        }
        g.drawString(font, "Броня: " + armor + " (\u272c x" + armor + ")", cx - 90, cy + 36, 0xFFFFFF);
        ItemStack hand = companion.getMainHandItem();
        g.drawString(font, "В руке: " + (hand.isEmpty() ? "пусто" : hand.getDisplayName().getString()), cx - 90, cy + 54, 0xFFFFFF);
        g.drawString(font, "Позиция: " + companion.blockPosition().getX() + ", " + companion.blockPosition().getY() + ", " + companion.blockPosition().getZ(), cx - 90, cy + 72, 0xFFFFFF);
        Mind m = companion.mind();
        g.drawString(font, "Делает: " + m.current.title, cx - 90, cy + 92, 0xFFFF80);
        g.drawString(font, "Причина: " + m.reason, cx - 90, cy + 108, 0xAAAAAA);
    }

    private void drawBar(GuiGraphics g, int x, int y, int w, int h, float pct, int color) {
        g.fill(x, y, x + w, y + h, 0xFF505050);
        int fill = (int) (w * Math.clamp(pct, 0, 1));
        if (fill > 0) g.fill(x, y, x + fill, y + h, color);
    }

    private void drawInventory(GuiGraphics g) {
        int cx = width / 2;
        int cy = height / 2 - 50;
        g.drawString(font, "Инвентарь " + companion.mindName, cx - 90, cy, 0xFFFFFF);
        int row = 0;
        for (int i = 0; i < companion.inventory.getContainerSize(); i++) {
            ItemStack stack = companion.inventory.getItem(i);
            if (stack.isEmpty()) continue;
            int ix = cx - 88 + (row % 9) * 20;
            int iy = cy + 16 + (row / 9) * 20;
            g.renderItem(stack, ix, iy);
            g.renderItemDecorations(font, stack, ix, iy);
            row++;
            if (row > 44) break;
        }
        if (row == 0) g.drawString(font, "Инвентарь пуст", cx - 35, cy + 30, 0xAAAAAA);
        g.drawString(font, "Кнопка 'Открыть инвентарь' ниже — полное управление вещами.", cx - 110, cy + 120, 0x808080);
    }

    private void drawInfo(GuiGraphics g) {
        int cx = width / 2;
        int cy = height / 2 - 50;
        g.drawString(font, "Личность:", cx - 90, cy, 0xFFFFFF);
        g.drawString(font, companion.mind().personality.describe(), cx - 90, cy + 14, 0xFFFFFF);
        g.drawString(font, "Отношения:", cx - 90, cy + 30, 0xFFFFFF);
        g.drawString(font, companion.mind().relationship.describe(), cx - 90, cy + 44, 0xFFFFFF);
        g.drawString(font, "Автономия: " + (companion.mind().autonomy ? "вкл" : "выкл"), cx - 90, cy + 60, 0xFFFFFF);
        g.drawString(font, "ИИ отвечает: " + (companion.enabled ? "вкл" : "выкл"), cx - 90, cy + 74, 0xFFFFFF);
        g.drawString(font, "Поручение: " + (companion.mind().order == null ? "нет" : companion.mind().order.title), cx - 90, cy + 90, 0xFFFFFF);
        long days = companion.mind().born < 0 ? 0 : (companion.level().getGameTime() - companion.mind().born) / 24000;
        g.drawString(font, "Дней в мире: " + days, cx - 90, cy + 106, 0xFFFFFF);
    }

    private void drawMemory(GuiGraphics g) {
        int cx = width / 2;
        int cy = height / 2 - 50;
        g.drawString(font, "Последние события:", cx - 90, cy, 0xFFFFFF);
        List<Mind.Episode> recent = companion.mind().memory.recent(20, 1);
        int y = cy + 14;
        int shown = 0;
        for (int i = recent.size() - 1; i >= 0 && shown < 14; i--) {
            Mind.Episode e = recent.get(i);
            g.drawString(font, "День " + e.day() + ": " + e.text(), cx - 90, y, 0xFFFFFF);
            y += 12;
            shown++;
        }
        if (shown == 0) g.drawString(font, "Воспоминаний пока нет", cx - 90, cy + 14, 0xAAAAAA);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
