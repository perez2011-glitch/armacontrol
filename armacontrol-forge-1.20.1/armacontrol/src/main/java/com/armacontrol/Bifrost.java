package com.armacontrol;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Guarda el destino elegido en el mapa como punto de Bifrost de Powerborne. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Bifrost {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArmaControl.MODID, "bifrost"), () -> "1", "1"::equals, "1"::equals);

    public record Mark(int x, int z) {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> { CHANNEL.registerMessage(0, Mark.class,
                (m, b) -> { b.writeInt(m.x()); b.writeInt(m.z()); },
                b -> new Mark(b.readInt(), b.readInt()),
                (m, c) -> {
                    c.get().enqueueWork(() -> mark(c.get().getSender(), m));
                    c.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER)); });
    }

    private static void mark(ServerPlayer p, Mark m) {
        if (p == null) return;
        ServerLevel level = p.serverLevel();
        if (!level.getWorldBorder().isWithinBounds(new BlockPos(m.x(), 0, m.z()))) {
            p.displayClientMessage(Component.literal("Ese punto está fuera del mundo"), true);
            return;
        }
        level.getChunk(m.x() >> 4, m.z() >> 4); // genera la zona para saber la altura
        // En el Nether el mapa de alturas daría el techo, así que se usa tu altura
        int y = level.dimensionType().hasCeiling() ? p.blockPosition().getY()
                : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.x(), m.z());
        try {
            CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
            data.putDouble("powerborne_bifrost_x", m.x() + 0.5);
            data.putDouble("powerborne_bifrost_y", y);
            data.putDouble("powerborne_bifrost_z", m.z() + 0.5);
            data.putString("powerborne_bifrost_dimension", level.dimension().location().toString());
            p.displayClientMessage(Component.literal("Bifrost marcado en " + m.x() + ", " + y + ", " + m.z()), true);
        } catch (ReflectiveOperationException ex) {
            p.displayClientMessage(Component.literal("No se pudo guardar el punto del Bifrost"), true);
        }
    }
}
