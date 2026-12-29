package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Bifrost;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/** Mapa del Bifrost: recuerda el terreno por el que pasas y solo se abre con la Stormbreaker. */
public class BifrostMapScreen extends Screen {
    private static final KeyMapping OPEN = new KeyMapping("key.armacontrol.bifrost_map",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.armacontrol");

    // Terreno explorado: por cada chunk, 256 bytes con el color de mapa de cada bloque
    private static final Map<Long, byte[]> CHUNKS = new HashMap<>();
    private static Path file;
    private static boolean changed;
    private static int ticks;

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
            if (e.phase != TickEvent.Phase.END || mc.player == null || mc.level == null) return;
            if (++ticks % 10 == 0) explore(mc);
            if (ticks % 1200 == 0) save();
            if (mc.screen == null && OPEN.consumeClick()) {
                if (holdsStormbreaker(mc)) mc.setScreen(new BifrostMapScreen());
                else mc.player.displayClientMessage(
                        Component.literal("Necesitas la Stormbreaker en la mano"), true);
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
            save();
            CHUNKS.clear();
            file = null;
        }
    }

    private static boolean holdsStormbreaker(Minecraft mc) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(mc.player.getMainHandItem().getItem());
        return id != null && id.toString().equals("powerborne:stormbreaker");
    }

    // Un archivo por mundo (o servidor) y dimensión
    private static Path currentFile(Minecraft mc) {
        String world = "mundo";
        if (mc.getSingleplayerServer() != null) {
            world = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
                    .toAbsolutePath().normalize().getFileName().toString();
        } else if (mc.getCurrentServer() != null) {
            world = mc.getCurrentServer().ip;
        }
        String name = (world + "_" + mc.level.dimension().location()).replaceAll("[^a-zA-Z0-9._-]", "_");
        return mc.gameDirectory.toPath().resolve("armacontrol_mapa").resolve(name + ".bin");
    }

    private static void explore(Minecraft mc) {
        Path now = currentFile(mc);
        if (!now.equals(file)) { // otro mundo u otra dimensión
            save();
            CHUNKS.clear();
            file = now;
            load();
        }
        int radius = mc.options.getEffectiveRenderDistance();
        ChunkPos center = mc.player.chunkPosition();
        int added = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = center.x + dx, z = center.z + dz;
                boolean near = Math.abs(dx) <= 1 && Math.abs(dz) <= 1; // lo cercano se actualiza
                if (!near && (added >= 40 || CHUNKS.containsKey(ChunkPos.asLong(x, z)))) continue;
                if (record(mc, x, z)) added++;
            }
        }
    }

    private static boolean record(Minecraft mc, int cx, int cz) {
        ChunkAccess chunk = mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        if (chunk == null) return false;
        byte[] colors = new byte[256];
        boolean any = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                pos.set((cx << 4) + x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), (cz << 4) + z);
                int id = mc.level.getBlockState(pos).getMapColor(mc.level, pos).id;
                colors[z * 16 + x] = (byte) id;
                if (id != 0) any = true;
            }
        }
        if (!any) return false;
        CHUNKS.put(ChunkPos.asLong(cx, cz), colors);
        changed = true;
        return true;
    }

    private static void load() {
        if (file == null || !Files.exists(file)) return;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                long key = in.readLong();
                byte[] colors = new byte[256];
                in.readFully(colors);
                CHUNKS.put(key, colors);
            }
        } catch (IOException ex) {
            CHUNKS.clear(); // archivo dañado: se vuelve a explorar
        }
    }

    private static void save() {
        if (file == null || !changed) return;
        try {
            Files.createDirectories(file.getParent());
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
                out.writeInt(CHUNKS.size());
                for (Map.Entry<Long, byte[]> entry : CHUNKS.entrySet()) {
                    out.writeLong(entry.getKey());
                    out.write(entry.getValue());
                }
            }
            changed = false;
        } catch (IOException ignored) {
            // se intentará de nuevo en el próximo guardado
        }
    }

    // ---------- Pantalla ----------

    private static final int PIXEL = 2; // tamaño en pantalla de cada punto del mapa

    private final ResourceLocation textureId = new ResourceLocation(ArmaControl.MODID, "bifrost_map");
    private DynamicTexture texture;
    private int scale = 2, columns, rows, left, top;
    private double centerX, centerZ, dragged;
    private boolean centered;
    private Integer markX, markZ;

    private BifrostMapScreen() {
        super(Component.literal("Bifrost"));
    }

    @Override
    protected void init() {
        if (!centered) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            centered = true;
        }
        columns = Math.max(64, (width - 16) / PIXEL);
        rows = Math.max(64, (height - 54) / PIXEL);
        left = (width - columns * PIXEL) / 2;
        top = 22;
        if (texture != null) texture.close();
        texture = new DynamicTexture(columns, rows, false);
        minecraft.getTextureManager().register(textureId, texture);
        paint();
    }

    private void paint() {
        NativeImage image = texture.getPixels();
        if (image == null) return;
        for (int i = 0; i < columns; i++) {
            for (int j = 0; j < rows; j++) {
                int x = worldX(left + i * PIXEL), z = worldZ(top + j * PIXEL);
                int rgb = ((x >> 7) + (z >> 7) & 1) == 0 ? 0x202030 : 0x282838; // sin explorar
                byte[] chunk = CHUNKS.get(ChunkPos.asLong(x >> 4, z >> 4));
                if (chunk != null) {
                    int color = MapColor.byId(chunk[(z & 15) * 16 + (x & 15)] & 255).col;
                    if (color != 0) rgb = color;
                }
                // NativeImage usa el orden azul-verde-rojo
                image.setPixelRGBA(i, j, 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | (rgb >> 16));
            }
        }
        texture.upload();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !holdsStormbreaker(minecraft)) onClose();
        else if (minecraft.level.getGameTime() % 20 == 0) paint();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.blit(textureId, left, top, columns * PIXEL, rows * PIXEL, 0, 0, columns, rows, columns, rows);
        dot(g, minecraft.player.getBlockX(), minecraft.player.getBlockZ(), 0xFFFFFFFF);
        if (markX != null) dot(g, markX, markZ, 0xFFFF40FF);

        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int bottom = top + rows * PIXEL + 4;
        String where = inside(mouseX, mouseY)
                ? "X " + worldX(mouseX) + "  Z " + worldZ(mouseY)
                : "Clic para marcar";
        g.drawCenteredString(font, where, width / 2, bottom, 0xFFFF80);
        g.drawCenteredString(font, "Arrastra para moverte   Rueda: zoom (x" + scale + ")",
                width / 2, bottom + 11, 0xAAAAAA);
    }

    private void dot(GuiGraphics g, int x, int z, int color) {
        int px = left + (int) ((x - centerX) / scale + columns / 2.0) * PIXEL;
        int py = top + (int) ((z - centerZ) / scale + rows / 2.0) * PIXEL;
        if (!inside(px, py)) return;
        g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
        g.fill(px - 2, py - 2, px + 2, py + 2, color);
    }

    private boolean inside(double mx, double my) {
        return mx >= left && my >= top && mx < left + columns * PIXEL && my < top + rows * PIXEL;
    }

    private int worldX(double mx) {
        return (int) Math.floor(centerX + ((mx - left) / PIXEL - columns / 2.0) * scale);
    }

    private int worldZ(double my) {
        return (int) Math.floor(centerZ + ((my - top) / PIXEL - rows / 2.0) * scale);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragged = 0;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        dragged += Math.abs(dx) + Math.abs(dy);
        centerX -= dx / PIXEL * scale;
        centerZ -= dy / PIXEL * scale;
        paint();
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        // Si no arrastraste, es un clic para marcar
        if (button == 0 && dragged < 3 && inside(mx, my)) {
            markX = worldX(mx);
            markZ = worldZ(my);
            Bifrost.CHANNEL.sendToServer(new Bifrost.Mark(markX, markZ));
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scale = delta > 0 ? Math.max(1, scale / 2) : Math.min(64, scale * 2);
        paint();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (OPEN.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void removed() {
        if (texture != null) {
            minecraft.getTextureManager().release(textureId);
            texture = null;
        }
        save();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
