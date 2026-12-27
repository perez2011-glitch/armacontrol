package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Bifrost;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Mapa para elegir el destino del Bifrost. */
public class BifrostMapScreen extends Screen {
    private static final KeyMapping OPEN = new KeyMapping("key.armacontrol.bifrost_map",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.armacontrol");

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent e) {
            e.register(OPEN);
        }
    }

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT)
    public static class Tick {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (e.phase == TickEvent.Phase.END && mc.player != null && mc.screen == null && OPEN.consumeClick()) {
                mc.setScreen(new BifrostMapScreen());
            }
        }
    }

    private static final int CELLS = 64;
    private final int[] colors = new int[CELLS * CELLS];
    private int scale = 2, centerX, centerZ, size, left, top;
    private Integer markX, markZ;

    private BifrostMapScreen() {
        super(Component.literal("Bifrost"));
    }

    @Override
    protected void init() {
        if (markX == null) {
            centerX = minecraft.player.getBlockX();
            centerZ = minecraft.player.getBlockZ();
        }
        size = Math.max(1, Math.min(width - 20, height - 60) / CELLS);
        left = (width - size * CELLS) / 2;
        top = 24;
        paint();
    }

    // Colores de las zonas que tu juego tiene cargadas; el resto sale en cuadrícula
    private void paint() {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                int x = centerX + (i - CELLS / 2) * scale, z = centerZ + (j - CELLS / 2) * scale;
                int color = ((x >> 7) + (z >> 7) & 1) == 0 ? 0xFF202030 : 0xFF282838;
                ChunkAccess chunk = minecraft.level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
                if (chunk != null) {
                    pos.set(x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), z);
                    int map = minecraft.level.getBlockState(pos).getMapColor(minecraft.level, pos).col;
                    if (map != 0) color = 0xFF000000 | map;
                }
                colors[i * CELLS + j] = color;
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                g.fill(left + i * size, top + j * size, left + (i + 1) * size, top + (j + 1) * size,
                        colors[i * CELLS + j]);
            }
        }
        dot(g, minecraft.player.getBlockX(), minecraft.player.getBlockZ(), 0xFFFFFFFF);
        if (markX != null) dot(g, markX, markZ, 0xFFFF40FF);

        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int bottom = top + CELLS * size + 6;
        String where = inside(mouseX, mouseY)
                ? "X " + worldX(mouseX) + "  Z " + worldZ(mouseY)
                : "Clic para marcar";
        g.drawCenteredString(font, where, width / 2, bottom, 0xFFFF80);
        g.drawCenteredString(font, "Rueda: zoom (x" + scale + ")   Flechas: mover", width / 2, bottom + 11, 0xAAAAAA);
    }

    private void dot(GuiGraphics g, int x, int z, int color) {
        int i = Math.floorDiv(x - centerX, scale) + CELLS / 2, j = Math.floorDiv(z - centerZ, scale) + CELLS / 2;
        if (i < 0 || j < 0 || i >= CELLS || j >= CELLS) return;
        int px = left + i * size + size / 2, py = top + j * size + size / 2;
        g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
        g.fill(px - 2, py - 2, px + 2, py + 2, color);
    }

    private boolean inside(double mx, double my) {
        return mx >= left && my >= top && mx < left + CELLS * size && my < top + CELLS * size;
    }

    private int worldX(double mx) {
        return centerX + ((int) (mx - left) / size - CELLS / 2) * scale;
    }

    private int worldZ(double my) {
        return centerZ + ((int) (my - top) / size - CELLS / 2) * scale;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0 || !inside(mx, my)) return super.mouseClicked(mx, my, button);
        markX = worldX(mx);
        markZ = worldZ(my);
        Bifrost.CHANNEL.sendToServer(new Bifrost.Mark(markX, markZ));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scale = delta > 0 ? Math.max(1, scale / 2) : Math.min(128, scale * 2);
        paint();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int dx = key == GLFW.GLFW_KEY_RIGHT ? 1 : key == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        int dz = key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_UP ? -1 : 0;
        if (dx == 0 && dz == 0) {
            if (OPEN.matches(key, scan)) {
                onClose();
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        centerX += dx * scale * 8;
        centerZ += dz * scale * 8;
        paint();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
