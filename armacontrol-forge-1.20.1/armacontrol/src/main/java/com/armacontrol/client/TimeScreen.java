package com.armacontrol.client;

import com.armacontrol.TimeDevice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Menú de la tablet temporal: elige a dónde viajar. */
public class TimeScreen extends Screen {
    private static final String[] NAMES = {"Presente", "Pasado (día 0)", "Futuro"};
    private static final String[] INFO = {"Vuelve donde estabas", "Tu mundo sin estrenar", "Un mundo en ruinas"};

    private TimeScreen() {
        super(Component.literal("Línea temporal"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new TimeScreen());
    }

    @Override
    protected void init() {
        String here = minecraft.level.dimension().location().toString();
        String[] places = {"minecraft:overworld", "armacontrol:pasado", "armacontrol:futuro"};
        for (int i = 0; i < NAMES.length; i++) {
            int destination = i;
            Button button = Button.builder(Component.literal(NAMES[i]), b -> {
                TimeDevice.CHANNEL.sendToServer(new TimeDevice.Travel(destination));
                onClose();
            }).bounds(width / 2 - 105, height / 2 - 52 + i * 36, 90, 20).build();
            button.active = !here.equals(places[i]); // el sitio donde ya estás sale apagado
            addRenderableWidget(button);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        int left = width / 2 - 125, top = height / 2 - 82;
        // Marco y pantalla de la tablet
        g.fill(left - 4, top - 4, left + 254, top + 174, 0xFF787E8A);
        g.fill(left - 2, top - 2, left + 252, top + 172, 0xFF262830);
        g.fill(left + 6, top + 6, left + 244, top + 164, 0xFF0E344E);
        g.drawCenteredString(font, title, width / 2, top + 14, 0x96F5FF);
        for (int i = 0; i < INFO.length; i++) {
            g.drawString(font, INFO[i], width / 2 - 5, height / 2 - 46 + i * 36, 0xCDEBF5);
        }
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
