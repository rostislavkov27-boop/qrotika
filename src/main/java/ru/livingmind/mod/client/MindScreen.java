package ru.livingmind.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Меню «что у него в голове»: прокручивается колесом мыши. */
public final class MindScreen extends Screen {
    private final List<String> source;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int scroll;

    private MindScreen(List<String> source) {
        super(Component.literal("Living Mind"));
        this.source = source;
    }

    public static void open(List<String> lines) {
        Minecraft.getInstance().setScreen(new MindScreen(lines));
    }

    @Override
    protected void init() {
        lines.clear();
        for (String s : source) lines.addAll(font.split(Component.literal(s), width - 40));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFD080);
        int visible = (height - 34) / 11;
        for (int i = 0; i < visible && scroll + i < lines.size(); i++)
            g.drawString(font, lines.get(scroll + i), 20, 26 + i * 11, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        int max = Math.max(0, lines.size() - (height - 34) / 11);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(delta) * 3));
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
