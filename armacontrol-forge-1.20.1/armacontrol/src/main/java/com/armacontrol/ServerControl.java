package com.armacontrol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class ServerControl {
    private static class Session {
        Entity weapon; Vec3 pos, vel; float yaw, pitch; int ticks;
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final List<Entity> PENDING = new ArrayList<>();

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || e.loadedFromDisk()) return;
        Entity en = e.getEntity();
        if (en instanceof LivingEntity || en instanceof ItemEntity) return;
        PENDING.add(en);
    }

    // Powerborne lanza "palladium:custom_projectile" y distingue las armas con etiquetas
    private static boolean isWeapon(Entity w, ResourceLocation id) {
        if (Config.ENTITIES.get().contains(id.toString())) return true;
        if (w.getTags().contains("powerborne.mjolnir_jump")) return false; // modo salto: vas montado
        boolean tagged = w.getTags().contains("powerborne.mjolnir_projectile")
                || w.getTags().contains("powerborne.stormbreaker_projectile");
        return tagged && returnTicks(w) == 0; // no tomar un arma que ya viene de vuelta
    }

    private static int returnTicks(Entity w) {
        return w.saveWithoutId(new CompoundTag()).getCompound("KubeJSPersistentData").getInt("ReturnTicks");
    }

    // Mismo comando que usa Powerborne: 0 = en vuelo, 1 = regresa a la mano
    private static void setReturnTicks(Entity w, int value) {
        if (w.getServer() == null) return;
        w.getServer().getCommands().performPrefixedCommand(
                w.createCommandSourceStack().withPermission(2).withSuppressedOutput(),
                "data merge entity @s {KubeJSPersistentData:{ReturnTicks:" + value + "}}");
    }

    private static void tryStart(Entity w) {
        if (w.isRemoved() || !(w.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = null;
        if (w instanceof TraceableEntity t && t.getOwner() instanceof ServerPlayer p) owner = p;
        if (owner == null && level.getNearestPlayer(w, 6) instanceof ServerPlayer p) owner = p;
        if (owner == null || !owner.isShiftKeyDown() || owner.distanceToSqr(w) > 64) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(w.getType());
        if (id == null) return;
        if (Config.DEBUG.get()) owner.sendSystemMessage(Component.literal("[armacontrol] entidad: " + id));
        if (!isWeapon(w, id) || SESSIONS.containsKey(owner.getUUID())) return;

        Session s = new Session();
        s.weapon = w;
        s.pos = w.position();
        s.yaw = owner.getYRot();
        s.pitch = owner.getXRot();
        s.vel = Vec3.directionFromRotation(s.pitch, s.yaw).scale(Config.SPEED.get());
        SESSIONS.put(owner.getUUID(), s);
        ServerPlayer target = owner;
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), new Network.Start(w.getId()));
    }

    public static void steer(ServerPlayer p, Network.Steer m) {
        if (p == null) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        if (m.stop()) { end(p); return; }
        if (Float.isFinite(m.yaw()) && Float.isFinite(m.pitch())) {
            s.yaw = m.yaw();
            s.pitch = Math.max(-90, Math.min(90, m.pitch()));
        }
    }

    private static void end(ServerPlayer p) {
        Session s = SESSIONS.remove(p.getUUID());
        if (s == null) return;
        if (!s.weapon.isRemoved()) {
            s.weapon.setDeltaMovement(s.vel.scale(0.4));
            s.weapon.hurtMarked = true;
            if (!s.weapon.getTags().isEmpty()) setReturnTicks(s.weapon, 1);
        }
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Network.Stop());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        List<Entity> news = new ArrayList<>(PENDING);
        PENDING.clear();
        news.forEach(ServerControl::tryStart);

        for (UUID uuid : new ArrayList<>(SESSIONS.keySet())) {
            Session s = SESSIONS.get(uuid);
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(uuid);
            if (p == null) { SESSIONS.remove(uuid); continue; }
            Entity w = s.weapon;
            if (w.isRemoved() || !p.isAlive() || w.level() != p.level()
                    || ++s.ticks > Config.SECONDS.get() * 20) { end(p); continue; }

            double speed = Config.SPEED.get(), t = Config.TURN.get();
            Vec3 want = Vec3.directionFromRotation(s.pitch, s.yaw);
            Vec3 dir = s.vel.normalize().scale(1 - t).add(want.scale(t));
            if (dir.lengthSqr() < 1.0E-4) dir = want;
            s.vel = dir.normalize().scale(speed);
            Vec3 next = s.pos.add(s.vel);

            HitResult hit = w.level().clip(new ClipContext(s.pos, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, w));
            // Pared o límite de distancia: se suelta el control
            if (hit.getType() != HitResult.Type.MISS
                    || next.distanceTo(p.position()) > Config.RANGE.get()) { end(p); continue; }

            // Si golpeó algo, Powerborne intenta devolverla: se mantiene en vuelo
            if (returnTicks(w) > 0) setReturnTicks(w, 0);

            s.pos = next;
            w.setPos(next.x, next.y, next.z);
            w.setDeltaMovement(s.vel);
            w.hasImpulse = true;
            Network.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> w),
                    new Network.Pos(w.getId(), next.x, next.y, next.z));
        }
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) end(p);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        SESSIONS.clear();
        PENDING.clear();
    }
}
