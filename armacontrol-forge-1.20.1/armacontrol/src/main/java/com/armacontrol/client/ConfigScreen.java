package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Config;
import java.util.function.DoubleConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Pantalla del botón "Config" de la lista de mods. Los cambios se aplican al momento. */
public class ConfigScreen extends Screen {
    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Register {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent e) {
            ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                    () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new ConfigScreen(parent)));
        }
    }

    private final Screen parent;
    private int slot;

    public ConfigScreen(Screen parent) {
        super(Component.literal("Control de Armas"));
        this.parent = parent;
    }

    private int x() { return width / 2 - 155 + (slot % 2) * 160; }
    private int y() { return 26 + (slot / 2) * 22; }

    @Override
    protected void init() {
        slot = 0;
        slider("Velocidad", 0.2, 3, 0.1, Config.SPEED.get(), v -> Config.SPEED.set(v));
        slider("Giro", 0.05, 1, 0.05, Config.TURN.get(), v -> Config.TURN.set(v));
        slider("Distancia Mjolnir", 0, 512, 8, Config.RANGE.get(), v -> Config.RANGE.set(v));
        slider("Segundos Mjolnir", 0, 120, 1, Config.SECONDS.get(), v -> Config.SECONDS.set((int) v));
        slider("Distancia Stormbreaker", 0, 512, 8, Config.RANGE_STORM.get(), v -> Config.RANGE_STORM.set(v));
        slider("Segundos Stormbreaker", 0, 120, 1, Config.SECONDS_STORM.get(), v -> Config.SECONDS_STORM.set((int) v));
        slider("Distancia cámara", 1, 10, 0.5, Config.CAMERA.get(), v -> Config.CAMERA.set(v));
        slider("Romper tras (s)", 0, 30, 1, Config.BREAK_SECONDS.get(), v -> Config.BREAK_SECONDS.set((int) v));
        slider("Mobs con poder %", 0, 100, 5, Config.MOB_CHANCE.get(), v -> Config.MOB_CHANCE.set((int) v));
        slider("Escudo tamaño", 0.1, 2, 0.05, Config.SHIELD_SCALE.get(), v -> Config.SHIELD_SCALE.set(v));
        slider("Escudo altura", -1, 1, 0.05, Config.SHIELD_Y.get(), v -> Config.SHIELD_Y.set(v));
        slider("Escudo separación", -1, 1, 0.02, Config.SHIELD_Z.get(), v -> Config.SHIELD_Z.set(v));

        addRenderableWidget(CycleButton.<ItemDisplayContext>builder(v -> Component.literal(
                        v == ItemDisplayContext.FIXED ? "Normal" : "De la mano"))
                .withValues(ItemDisplayContext.FIXED, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
                .withInitialValue(Config.SHIELD_VIEW.get())
                .create(x(), y(), 150, 20, Component.literal("Escudo vista"), (b, v) -> Config.SHIELD_VIEW.set(v)));
        slot++;
        addRenderableWidget(CycleButton.onOffBuilder(Config.DEBUG.get())
                .create(x(), y(), 150, 20, Component.literal("Debug"), (b, v) -> Config.DEBUG.set(v)));

        addRenderableWidget(Button.builder(Component.literal("Listo"), b -> onClose())
                .bounds(width / 2 - 75, height - 24, 150, 20).build());
    }

    private void slider(String name, double min, double max, double step, double now, DoubleConsumer save) {
        double start = Math.max(0, Math.min(1, (now - min) / (max - min)));
        AbstractSliderButton widget = new AbstractSliderButton(x(), y(), 150, 20, Component.empty(), start) {
            private double current = now;

            {
                updateMessage();
            }

            private String text() {
                if (current == 0 && (name.startsWith("Distancia M") || name.startsWith("Distancia S")
                        || name.startsWith("Segundos"))) return "sin límite";
                return step >= 1 ? String.valueOf((int) current) : String.format("%.2f", current);
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal(name + ": " + text()));
            }

            @Override
            protected void applyValue() {
                current = Math.round((min + value * (max - min)) / step) * step;
                current = Math.max(min, Math.min(max, current));
                save.accept(current);
            }
        };
        addRenderableWidget(widget);
        slot++;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        Config.SPEC.save();
        minecraft.setScreen(parent);
    }
}
