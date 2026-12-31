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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
    private static final Set<Long> FRESH = new HashSet<>(); // chunks ya dibujados en esta sesión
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
            FRESH.clear();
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
            FRESH.clear();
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
                if (!near && (added >= 40 || FRESH.contains(ChunkPos.asLong(x, z)))) continue;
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
                int wx = (cx << 4) + x, wz = (cz << 4) + z;
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(wx, y, wz);
                MapColor color = mc.level.getBlockState(pos).getMapColor(mc.level, pos);
                int shade = 0; // 0 normal, 1 claro, 2 oscuro
                if (color == MapColor.WATER) {
                    int depth = 1;
                    while (depth < 12 && !mc.level.getFluidState(pos.set(wx, y - depth, wz)).isEmpty()) depth++;
                    boolean dots = ((wx + wz) & 1) == 0; // degradado según la profundidad
                    if (depth <= 2 || depth <= 4 && dots) shade = 1;
                    else if (depth >= 10 || depth >= 7 && dots) shade = 2;
                } else {
                    // Relieve: se compara con la altura del bloque del norte
                    int north = z > 0 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z - 1)
                            : mc.level.getChunkSource().hasChunk(cx, cz - 1)
                            ? mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz - 1) - 1 : y;
                    shade = y > north ? 1 : y < north ? 2 : 0;
                }
                colors[z * 16 + x] = (byte) (color.id | shade << 6);
                if (color.id != 0) any = true;
            }
        }
        if (!any) return false;
        CHUNKS.put(ChunkPos.asLong(cx, cz), colors);
        FRESH.add(ChunkPos.asLong(cx, cz));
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

    private final ResourceLocation textureId = new ResourceLocation(ArmaControl.MODID, "bifrost_map");
    private DynamicTexture texture;
    private double zoom = 2; // puntos del mapa por bloque
    private int columns, rows, mapWidth, mapHeight, left, top;
    private double detail; // puntos del mapa por cada unidad de la interfaz
    private double centerX, centerZ, dragged;
    private boolean centered, dirty, onMap;
    private static final int PANEL = 100; // ancho del panel de coordenadas
    private EditBox boxX, boxZ;
    private String textX = "", textZ = "";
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
        left = 8;
        top = 22;
        mapWidth = width - 20 - PANEL;
        mapHeight = height - 54;
        // Un punto por píxel real de la pantalla (hasta 3, para no dar tirones)
        detail = Math.max(1, Math.min(3, minecraft.getWindow().getGuiScale()));
        columns = (int) (mapWidth * detail);
        rows = (int) (mapHeight * detail);
        if (texture != null) texture.close();
        texture = new DynamicTexture(columns, rows, false);
        minecraft.getTextureManager().register(textureId, texture);

        int px = width - PANEL - 4;
        boxX = coordinateBox(px, top + 24, "X", textX);
        boxZ = coordinateBox(px, top + 60, "Z", textZ);
        addRenderableWidget(Button.builder(Component.literal("Marcar"), b -> markTyped())
                .bounds(px, top + 86, PANEL, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Mi posición"), b -> {
            boxX.setValue(String.valueOf(minecraft.player.getBlockX()));
            boxZ.setValue(String.valueOf(minecraft.player.getBlockZ()));
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            dirty = true;
        }).bounds(px, top + 110, PANEL, 20).build());
        paint();
    }

    private EditBox coordinateBox(int x, int y, String name, String value) {
        EditBox box = new EditBox(font, x + 1, y, PANEL - 2, 18, Component.literal(name));
        box.setMaxLength(9);
        box.setFilter(text -> text.matches("-?[0-9]*")); // solo números enteros
        box.setValue(value);
        box.setResponder(text -> {
            if (name.equals("X")) textX = text;
            else textZ = text;
        });
        return addRenderableWidget(box);
    }

    private void markTyped() {
        try {
            int x = Math.max(-29999000, Math.min(29999000, Integer.parseInt(boxX.getValue())));
            int z = Math.max(-29999000, Math.min(29999000, Integer.parseInt(boxZ.getValue())));
            mark(x, z);
            centerX = x;
            centerZ = z;
            dirty = true;
        } catch (NumberFormatException ex) {
            minecraft.player.displayClientMessage(Component.literal("Escribe la X y la Z"), true);
        }
    }

    private void mark(int x, int z) {
        markX = x;
        markZ = z;
        Bifrost.CHANNEL.sendToServer(new Bifrost.Mark(x, z));
    }

    private void paint() {
        dirty = false;
        NativeImage image = texture.getPixels();
        if (image == null) return;
        long lastKey = Long.MIN_VALUE;
        byte[] chunk = null;
        for (int i = 0; i < columns; i++) {
            int x = (int) Math.floor(centerX + (i - columns / 2.0) / zoom);
            for (int j = 0; j < rows; j++) {
                int z = (int) Math.floor(centerZ + (j - rows / 2.0) / zoom);
                long key = ChunkPos.asLong(x >> 4, z >> 4);
                if (key != lastKey) {
                    chunk = CHUNKS.get(key);
                    lastKey = key;
                }
                int rgb = ((x >> 7) + (z >> 7) & 1) == 0 ? 0x202030 : 0x282838; // sin explorar
                if (chunk != null) {
                    int value = chunk[(z & 15) * 16 + (x & 15)] & 255;
                    int color = MapColor.byId(value & 63).col;
                    if (color != 0) {
                        int shade = value >> 6;
                        int light = shade == 1 ? 255 : shade == 2 ? 180 : 220;
                        rgb = ((color >> 16 & 255) * light / 255) << 16
                                | ((color >> 8 & 255) * light / 255) << 8 | (color & 255) * light / 255;
                    }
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
        if (dirty) paint(); // como mucho una vez por fotograma
        renderBackground(g);
        g.fill(left - 2, top - 2, left + mapWidth + 2, top + mapHeight + 2, 0xFF6A4FB0); // marco
        g.blit(textureId, left, top, mapWidth, mapHeight, 0, 0, columns, rows, columns, rows);
        dot(g, minecraft.player.getBlockX(), minecraft.player.getBlockZ(), 0xFFFFFFFF);
        if (markX != null) dot(g, markX, markZ, 0xFFFF40FF);

        int px = width - PANEL - 4;
        g.drawString(font, "Coordenada X", px, top + 12, 0xFFFFFF);
        g.drawString(font, "Coordenada Z", px, top + 48, 0xFFFFFF);
        if (markX != null) {
            g.drawString(font, "Marcado:", px, top + 138, 0xFF80FF);
            g.drawString(font, markX + ", " + markZ, px, top + 149, 0xFF80FF);
        }
        super.render(g, mouseX, mouseY, partial); // cajas y botones
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int bottom = top + mapHeight + 5;
        String where = inside(mouseX, mouseY)
                ? "X " + worldX(mouseX) + "  Z " + worldZ(mouseY)
                : "Clic para marcar";
        g.drawCenteredString(font, where, left + mapWidth / 2, bottom, 0xFFFF80);
        g.drawCenteredString(font, "Arrastra para moverte   Rueda: zoom   Espacio: centrar",
                left + mapWidth / 2, bottom + 11, 0xAAAAAA);
    }

    private void dot(GuiGraphics g, int x, int z, int color) {
        int px = left + (int) (((x + 0.5 - centerX) * zoom + columns / 2.0) / detail);
        int py = top + (int) (((z + 0.5 - centerZ) * zoom + rows / 2.0) / detail);
        if (!inside(px, py)) return;
        g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
        g.fill(px - 2, py - 2, px + 2, py + 2, color);
    }

    private boolean inside(double mx, double my) {
        return mx >= left && my >= top && mx < left + mapWidth && my < top + mapHeight;
    }

    private int worldX(double mx) {
        return (int) Math.floor(centerX + ((mx - left) * detail - columns / 2.0) / zoom);
    }

    private int worldZ(double my) {
        return (int) Math.floor(centerZ + ((my - top) * detail - rows / 2.0) / zoom);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragged = 0;
        onMap = inside(mx, my);
        if (!onMap) return super.mouseClicked(mx, my, button);
        setFocused(null);
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!onMap) return super.mouseDragged(mx, my, button, dx, dy);
        dragged += Math.abs(dx) + Math.abs(dy);
        centerX -= dx * detail / zoom;
        centerZ -= dy * detail / zoom;
        dirty = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        // Si no arrastraste, es un clic para marcar
        if (!onMap) return super.mouseReleased(mx, my, button);
        onMap = false;
        if (button == 0 && dragged < 3 && inside(mx, my)) {
            int x = worldX(mx), z = worldZ(my);
            boxX.setValue(String.valueOf(x));
            boxZ.setValue(String.valueOf(z));
            mark(x, z);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        zoom = delta > 0 ? Math.min(16, zoom * 2) : Math.max(1.0 / 16, zoom / 2);
        dirty = true;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        // Mientras escribes, las teclas son para la caja
        if (getFocused() instanceof EditBox) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                markTyped();
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (key == GLFW.GLFW_KEY_SPACE) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            dirty = true;
            return true;
        }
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
