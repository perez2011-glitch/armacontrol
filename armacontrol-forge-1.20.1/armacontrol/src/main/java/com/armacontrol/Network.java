package com.armacontrol;

import com.armacontrol.client.ClientControl;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class Network {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArmaControl.MODID, "main"), () -> "1", "1"::equals, "1"::equals);

    public record Start(int id) {}
    public record Stop() {}
    public record Pos(int id, double x, double y, double z) {}
    public record Steer(float yaw, float pitch, boolean stop) {}

    public static void register() {
        CHANNEL.registerMessage(0, Start.class, (m, b) -> b.writeVarInt(m.id), b -> new Start(b.readVarInt()),
                (m, c) -> client(c, () -> ClientControl.start(m.id)), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Stop.class, (m, b) -> {}, b -> new Stop(),
                (m, c) -> client(c, ClientControl::stop), Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Pos.class,
                (m, b) -> { b.writeVarInt(m.id); b.writeDouble(m.x); b.writeDouble(m.y); b.writeDouble(m.z); },
                b -> new Pos(b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble()),
                (m, c) -> client(c, () -> ClientControl.position(m.id, m.x, m.y, m.z)),
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, Steer.class,
                (Steer m, FriendlyByteBuf b) -> { b.writeFloat(m.yaw); b.writeFloat(m.pitch); b.writeBoolean(m.stop); },
                b -> new Steer(b.readFloat(), b.readFloat(), b.readBoolean()),
                (m, c) -> {
                    c.get().enqueueWork(() -> ServerControl.steer(c.get().getSender(), m));
                    c.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    private static void client(Supplier<NetworkEvent.Context> c, Runnable r) {
        c.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> r.run()));
        c.get().setPacketHandled(true);
    }
}
