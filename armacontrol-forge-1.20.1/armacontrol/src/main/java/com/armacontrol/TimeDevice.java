package com.armacontrol;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Aparato de viaje en el tiempo: lleva a una copia intacta del mundo (misma semilla) y trae de vuelta. */
public class TimeDevice extends Item {
    private static final ResourceLocation ID = new ResourceLocation(ArmaControl.MODID, "dispositivo_temporal");
    private static final ResourceKey<Level> PAST = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(ArmaControl.MODID, "pasado"));
    private static final String RETURN = "armacontrolPresente", CHOICE = "armacontrolDestino";
    private static final int EVERY = 5, LAST = 100; // una foto cada 5 días, hasta el día 100

    // El día 0 es el mundo recién creado; los demás son fotos guardadas
    private static ResourceKey<Level> dimension(int day) {
        return day == 0 ? PAST : ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation(ArmaControl.MODID, "dia_" + day));
    }

    private static boolean isPast(ResourceKey<Level> key) {
        return key.location().getNamespace().equals(ArmaControl.MODID)
                && (key == PAST || key.location().getPath().startsWith("dia_"));
    }

    private static Path marker(MinecraftServer server, int day) {
        return DimensionType.getStorageFolder(dimension(day), server.getWorldPath(LevelResource.ROOT))
                .resolve("foto.ok");
    }

    private static List<Integer> days(MinecraftServer server) {
        List<Integer> days = new ArrayList<>();
        days.add(0);
        for (int day = EVERY; day <= LAST; day += EVERY) {
            if (Files.exists(marker(server, day))) days.add(day);
        }
        return days;
    }

    // Guarda una copia del mundo normal al llegar a los días 5, 10, 15...
    @Mod.EventBusSubscriber(modid = ArmaControl.MODID)
    public static class Snapshots {
        private static final Set<Integer> FAILED = new HashSet<>();

        @SubscribeEvent
        public static void tick(TickEvent.ServerTickEvent e) {
            MinecraftServer server = e.getServer();
            if (e.phase != TickEvent.Phase.END || server.getTickCount() % 100 != 50) return;
            int day = (int) (server.overworld().getDayTime() / 24000L) / EVERY * EVERY;
            if (day < EVERY || day > LAST || FAILED.contains(day) || Files.exists(marker(server, day))) return;
            if (server.getLevel(dimension(day)) == null) return;

            tell(server, "Guardando el día " + day + "... puede haber un tirón");
            try {
                server.getPlayerList().saveAll();
                server.overworld().save(null, true, false); // escribe todo en disco antes de copiar
                Path world = server.getWorldPath(LevelResource.ROOT);
                Path copy = marker(server, day).getParent();
                for (String folder : new String[] {"region", "entities", "poi"}) {
                    copy(world.resolve(folder), copy.resolve(folder));
                }
                Files.writeString(marker(server, day), "ok");
                tell(server, "Día " + day + " guardado");
            } catch (IOException | RuntimeException ex) {
                FAILED.add(day);
                tell(server, "No se pudo guardar el día " + day + ": " + ex.getMessage());
            }
        }

        @SubscribeEvent
        public static void stopped(ServerStoppedEvent e) {
            FAILED.clear();
        }

        private static void tell(MinecraftServer server, String text) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.displayClientMessage(Component.literal(text), false);
            }
        }

        private static void copy(Path from, Path to) throws IOException {
            if (!Files.isDirectory(from)) return;
            Files.createDirectories(to);
            try (Stream<Path> files = Files.list(from)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    Files.copy(file, to.resolve(file.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    public TimeDevice() {
        super(new Item.Properties().stacksTo(1));
    }

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Register {
        @SubscribeEvent
        public static void items(RegisterEvent e) {
            e.register(ForgeRegistries.Keys.ITEMS, helper -> helper.register(ID, new TimeDevice()));
        }

        @SubscribeEvent
        public static void tabs(BuildCreativeModeTabContentsEvent e) {
            if (e.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            Item item = ForgeRegistries.ITEMS.getValue(ID);
            if (item != null) e.accept(new ItemStack(item));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) choose(p);
            else travel(p);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    // Agachado: cambia el día al que vas a viajar
    private void choose(ServerPlayer p) {
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        List<Integer> days = days(p.server);
        int day = days.get((days.indexOf(saved.getInt(CHOICE)) + 1) % days.size());
        saved.putInt(CHOICE, day);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
        p.displayClientMessage(Component.literal("Destino: " + (day == 0 ? "Día 0 (mundo nuevo)" : "Día " + day)
                + "  [" + days.size() + " disponibles]"), true);
    }

    private void travel(ServerPlayer p) {
        p.getCooldowns().addCooldown(this, 100);
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        ResourceKey<Level> here = p.level().dimension();

        if (isPast(here)) { // volver al presente, al mismo sitio desde el que saliste
            ServerLevel present = p.server.overworld();
            CompoundTag back = saved.getCompound(RETURN);
            if (back.isEmpty()) {
                jump(p, present, present.getSharedSpawnPos().getX() + 0.5,
                        present.getSharedSpawnPos().getY(), present.getSharedSpawnPos().getZ() + 0.5);
            } else {
                jump(p, present, back.getDouble("x"), back.getDouble("y"), back.getDouble("z"));
            }
            p.displayClientMessage(Component.literal("De vuelta al presente"), true);
            return;
        }

        if (here != Level.OVERWORLD) {
            p.displayClientMessage(Component.literal("Solo funciona desde el mundo normal"), true);
            return;
        }
        int day = saved.getInt(CHOICE);
        if (!days(p.server).contains(day)) day = 0;
        ServerLevel past = p.server.getLevel(dimension(day));
        if (past == null) {
            p.displayClientMessage(Component.literal("El pasado no está disponible: reinicia el mundo"), true);
            return;
        }
        CompoundTag back = new CompoundTag();
        back.putDouble("x", p.getX());
        back.putDouble("y", p.getY());
        back.putDouble("z", p.getZ());
        saved.put(RETURN, back);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);

        int x = p.getBlockX(), z = p.getBlockZ();
        past.getChunk(x >> 4, z >> 4); // genera la zona antes de mirar la altura
        int y = past.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        jump(p, past, x + 0.5, y, z + 0.5);
        p.displayClientMessage(Component.literal("Has viajado al día " + day), true);
    }

    private static void jump(ServerPlayer p, ServerLevel to, double x, double y, double z) {
        flash(p.serverLevel(), p);
        p.stopRiding();
        p.teleportTo(to, x, y, z, p.getYRot(), p.getXRot());
        p.fallDistance = 0;
        flash(to, p);
    }

    private static void flash(ServerLevel level, ServerPlayer p) {
        level.sendParticles(ParticleTypes.FLASH, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY() + 1, p.getZ(), 80, 0.4, 0.8, 0.4, 0.2);
        level.playSound(null, p.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.6F);
    }
}
