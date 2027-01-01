package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Recruits;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Pantalla de reclutamiento (tecla J). */
public class RecruitScreen extends Screen {
    private static final KeyMapping OPEN = new KeyMapping("key.armacontrol.abrir_reclutas",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.armacontrol");
    private static final String[] NAMES = {"Capitán", "Thor", "Sentry", "Spider-Man", "Hulk", "Superman"};

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent e) {
            e.register(OPEN);
        }
    }

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT)
    public static class Events {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (e.phase == TickEvent.Phase.END && mc.player != null && mc.screen == null && OPEN.consumeClick()) {
                mc.setScreen(new RecruitScreen());
            }
        }
    }

    private RecruitScreen() {
        super(Component.literal("Reclutamiento"));
    }

    @Override
    protected void init() {
        for (int i = 0; i < NAMES.length; i++) {
            int power = i;
            addRenderableWidget(Button.builder(Component.literal(NAMES[i]),
                            b -> Recruits.CHANNEL.sendToServer(new Recruits.Order(power)))
                    .bounds(width / 2 - 155 + (i % 2) * 160, 40 + (i / 2) * 26, 150, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Despedir a todos"),
                        b -> Recruits.CHANNEL.sendToServer(new Recruits.Order(-1)))
                .bounds(width / 2 - 75, 126, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cerrar"), b -> onClose())
                .bounds(width / 2 - 75, 152, 150, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 18, 0xFFD65C);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
