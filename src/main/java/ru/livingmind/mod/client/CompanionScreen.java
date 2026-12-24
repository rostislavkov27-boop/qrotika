package ru.livingmind.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import ru.livingmind.mod.CompanionEntity;
import ru.livingmind.mod.CompanionMenu;

import java.util.ArrayList;
import java.util.List;

/** Окно компаньона с вкладками: состояние, вещи, информация, память. */
public final class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {
    private static final String[] TABS = {"Статус", "Вещи", "Инфо", "Память"};
    private static final EquipmentSlot[] GEAR = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] EMPTY = {"правая рука", "левая рука", "без шлема", "без нагрудника", "без поножей", "без ботинок"};
    private static final int LINE = 10, VISIBLE = 16;

    private final Button[] buttons = new Button[TABS.length];
    private List<String> info = List.of(), memory = List.of();
    private int tab, scroll;

    public CompanionScreen(CompanionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 196;
        imageHeight = 206;
    }

    public static void receive(int containerId, List<String> info, List<String> memory) {
        if (Minecraft.getInstance().screen instanceof CompanionScreen s && s.menu.containerId == containerId) {
            s.info = info;
            s.memory = memory;
        }
    }

    @Override
    protected void init() {
        super.init();
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            buttons[i] = addRenderableWidget(Button.builder(Component.literal(TABS[i]), b -> select(n))
                    .bounds(leftPos + 4 + i * 47, topPos + 4, 47, 16).build());
        }
        select(tab);
    }

    private void select(int n) {
        tab = n;
        scroll = 0;
        menu.showSlots = n == 1;
        for (int i = 0; i < buttons.length; i++) buttons[i].active = i != n;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
        CompanionEntity c = menu.companion();
        if (tab == 0 && c != null)
            for (int i = 0; i < GEAR.length; i++) {
                ItemStack stack = c.getItemBySlot(GEAR[i]);
                int x = leftPos + 82, y = topPos + 96 + i * 17;
                if (!stack.isEmpty() && mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16)
                    g.renderTooltip(font, stack, mouseX, mouseY);
            }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        // Серая панель с фаской, как в ванильных окнах
        g.fill(x - 1, y - 1, x + imageWidth + 1, y + imageHeight + 1, 0xFF000000);
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF555555);
        g.fill(x, y, x + imageWidth - 2, y + imageHeight - 2, 0xFFFFFFFF);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFFC6C6C6);
        if (tab == 0) status(g, mouseX, mouseY);
        else if (tab == 1) {
            for (Slot slot : menu.slots) {
                int sx = x + slot.x - 1, sy = y + slot.y - 1;
                g.fill(sx, sy, sx + 18, sy + 18, 0xFF373737);
                g.fill(sx + 1, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF);
                g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);
            }
        } else text(g, tab == 2 ? info : memory);
    }

    private void status(GuiGraphics g, int mouseX, int mouseY) {
        CompanionEntity c = menu.companion();
        int x = leftPos, y = topPos;
        g.fill(x + 8, y + 36, x + 76, y + 198, 0xFF1E1E1E);
        if (c == null) return;
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + 42, y + 172, 55, x + 42 - mouseX, y + 85 - mouseY, c);
        bar(g, y + 36, "Здоровье", Math.round(c.getHealth()), Math.round(c.getMaxHealth()), 0xFFC0392B);
        bar(g, y + 55, "Сытость", menu.hunger(), 20, 0xFFB9770E);
        bar(g, y + 74, "Броня", c.getArmorValue(), 20, 0xFF5D6D7E);
        for (int i = 0; i < GEAR.length; i++) {
            ItemStack stack = c.getItemBySlot(GEAR[i]);
            int iy = y + 96 + i * 17;
            g.fill(x + 82, iy, x + 98, iy + 16, 0xFF8B8B8B);
            g.renderItem(stack, x + 82, iy);
            String name = stack.isEmpty() ? EMPTY[i] : stack.getHoverName().getString();
            g.drawString(font, font.plainSubstrByWidth(name, 88), x + 102, iy + 4, stack.isEmpty() ? 0x777777 : 0x202020, false);
        }
    }

    private void bar(GuiGraphics g, int y, String name, int value, int max, int color) {
        int x = leftPos + 82;
        g.drawString(font, name + ": " + value + "/" + max, x, y, 0x303030, false);
        g.fill(x, y + 10, x + 106, y + 15, 0xFF373737);
        g.fill(x + 1, y + 11, x + 1 + 104 * Math.max(0, Math.min(value, max)) / Math.max(1, max), y + 14, color);
    }

    private List<FormattedCharSequence> wrap(List<String> source, List<Boolean> headers) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (String s : source) {
            boolean header = s.startsWith("# ");
            for (FormattedCharSequence line : font.split(Component.literal(header ? s.substring(2) : s), 170)) {
                out.add(line);
                headers.add(header);
            }
        }
        return out;
    }

    private void text(GuiGraphics g, List<String> source) {
        g.fill(leftPos + 8, topPos + 34, leftPos + imageWidth - 8, topPos + 198, 0xFF242424);
        List<Boolean> headers = new ArrayList<>();
        List<FormattedCharSequence> lines = wrap(source, headers);
        scroll = Math.max(0, Math.min(scroll, lines.size() - VISIBLE));
        for (int i = 0; i < VISIBLE && scroll + i < lines.size(); i++)
            g.drawString(font, lines.get(scroll + i), leftPos + 13, topPos + 37 + i * LINE,
                    headers.get(scroll + i) ? 0xFFD060 : 0xE8E8E8);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 23, 0x303030, false);
        if (tab == 1) g.drawString(font, "Ваш инвентарь", 26, 113, 0x303030, false);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (tab < 2) return super.mouseScrolled(x, y, delta);
        scroll = Math.max(0, scroll - (int) Math.signum(delta) * 3);
        return true;
    }
}
