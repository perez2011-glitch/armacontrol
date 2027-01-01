package com.armacontrol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/** La telequinesis de Sentry y The Void agarra el Mjolnir y la Stormbreaker, y a los 4 segundos los rompe. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Telekinesis {
    private static final String HELD = "armacontrol.held", OWNER = "armacontrolHeldOwner";
    private static final int BREAK_TICKS = 4 * 20;

    private static class Grab {
        Entity weapon; boolean mjolnir; int ticks;
    }

    private static final Map<UUID, Grab> GRABS = new HashMap<>();
    private static final List<Entity> STALE = new ArrayList<>(); // quedaron agarradas al cerrar el mundo

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.loadedFromDisk() && e.getEntity().getTags().contains(HELD)) {
            STALE.add(e.getEntity());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        GRABS.clear();
        STALE.clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        STALE.forEach(Telekinesis::release);
        STALE.clear();
        // Si el jugador se desconectó, se suelta
        for (UUID id : new ArrayList<>(GRABS.keySet())) {
            if (e.getServer().getPlayerList().getPlayer(id) == null) release(GRABS.remove(id).weapon);
        }

        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            Grab grab = GRABS.get(p.getUUID());
            boolean using = p.isAlive() && usingTelekinesis(p);
            if (grab == null) {
                if (using && p.tickCount % 4 == 0) grab(p);
                continue;
            }
            if (!using || grab.weapon.isRemoved() || grab.weapon.level() != p.level()) {
                release(grab.weapon);
                GRABS.remove(p.getUUID());
                continue;
            }
            hold(p, grab);
        }
    }

    // Pregunta a Palladium si la habilidad de telequinesis está activa
    private static boolean usingTelekinesis(ServerPlayer p) {
        try {
            var check = Class.forName("net.threetag.palladium.power.ability.AbilityUtil")
                    .getMethod("isEnabled", LivingEntity.class, ResourceLocation.class, String.class);
            for (String power : new String[] {"sentry", "void"}) {
                if ((Boolean) check.invoke(null, p, new ResourceLocation("powerborne", power), "telekinesis_timer")) {
                    return true;
                }
            }
        } catch (ReflectiveOperationException ex) {
            return false;
        }
        return false;
    }

    // Agarra el arma a la que estás mirando (hasta 9 bloques)
    private static void grab(ServerPlayer p) {
        Vec3 eyes = p.getEyePosition();
        Vec3 end = eyes.add(p.getLookAngle().scale(9));
        Entity best = null;
        double closest = Double.MAX_VALUE;
        for (Entity entity : p.serverLevel().getEntities(p, new AABB(eyes, end).inflate(1.5))) {
            Entity weapon = entity.getVehicle() != null ? entity.getVehicle() : entity;
            boolean resting = weapon instanceof ArmorStand && !weapon.getTags().contains("powerborne.fresh")
                    && (weapon.getTags().contains("powerborne.mjolnir")
                    || weapon.getTags().contains("powerborne.stormbreaker"));
            boolean flying = weapon.getTags().contains("powerborne.mjolnir_projectile")
                    || weapon.getTags().contains("powerborne.stormbreaker_projectile");
            if (!resting && !flying || weapon.getTags().contains(HELD)) continue;
            AABB box = weapon.getBoundingBox().inflate(0.9);
            if (!box.contains(eyes) && box.clip(eyes, end).isEmpty()) continue;
            double distance = weapon.distanceToSqr(p);
            if (distance < closest) {
                closest = distance;
                best = weapon;
            }
        }
        if (best == null) return;

        Grab grab = new Grab();
        grab.weapon = best;
        grab.mjolnir = best.getTags().contains("powerborne.mjolnir")
                || best.getTags().contains("powerborne.mjolnir_projectile");
        GRABS.put(p.getUUID(), grab);
        best.addTag(HELD);
        best.setNoGravity(true);
        if (best instanceof ArmorStand) {
            // Sin dueño mientras está agarrada: así no puede llamarla
            String owner = best.saveWithoutId(new CompoundTag())
                    .getCompound("KubeJSPersistentData").getString("OwnerUUID");
            best.getPersistentData().putString(OWNER, owner);
            setOwner(best, "");
        }
    }

    private static void hold(ServerPlayer p, Grab grab) {
        Entity weapon = grab.weapon;
        Vec3 spot = p.getEyePosition().add(p.getLookAngle().scale(3)).subtract(0, 0.6, 0);
        weapon.setPos(spot.x, spot.y, spot.z);
        weapon.setDeltaMovement(Vec3.ZERO);
        weapon.hasImpulse = true;
        grab.ticks++;
        if (grab.ticks % 10 == 1) forget(p, weapon); // fuera de las listas de "Call Weapon"

        ServerLevel level = p.serverLevel();
        boolean isVoid = ServerControl.readPowers(p).contains("powerborne:void");
        level.sendParticles(new DustParticleOptions(isVoid ? new Vector3f(0.05F, 0, 0.08F)
                        : new Vector3f(1.0F, 0.85F, 0.2F), 1.0F),
                weapon.getX(), weapon.getY() + 0.6, weapon.getZ(), 2 + grab.ticks / 10, 0.3, 0.3, 0.3, 0);
        if (grab.ticks % 20 == 0) {
            level.playSound(null, weapon.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
                    0.5F, 0.8F + grab.ticks / 100.0F);
        }
        int filled = grab.ticks * 8 / BREAK_TICKS;
        p.displayClientMessage(Component.literal("Rompiendo " + "■".repeat(filled) + "□".repeat(8 - filled)), true);
        if (grab.ticks < BREAK_TICKS) return;

        GRABS.remove(p.getUUID());
        if (!(weapon instanceof ArmorStand) && weapon instanceof TraceableEntity thrown
                && thrown.getOwner() instanceof ServerPlayer owner) {
            try { // que Powerborne no le devuelva una copia al lanzador
                CompoundTag data = (CompoundTag) owner.getClass().getMethod("kjs$getPersistentData").invoke(owner);
                data.remove(grab.mjolnir ? "MjolnirThrownItem" : "StormbreakerThrownItem");
            } catch (ReflectiveOperationException ex) {
                release(weapon);
                return;
            }
        }
        for (Entity rider : new ArrayList<>(weapon.getPassengers())) rider.discard();
        weapon.discard();
        BreakWeapon.shatter(level, weapon, new ResourceLocation(ArmaControl.MODID,
                grab.mjolnir ? "fragmento_mjolnir" : "fragmento_stormbreaker"));
    }

    private static void release(Entity weapon) {
        if (weapon.isRemoved()) return;
        weapon.removeTag(HELD);
        weapon.setNoGravity(false);
        if (weapon instanceof ArmorStand) setOwner(weapon, weapon.getPersistentData().getString(OWNER));
    }

    private static void setOwner(Entity stand, String owner) {
        if (stand.getServer() == null || !owner.matches("[0-9a-fA-F-]*")) return;
        stand.getServer().getCommands().performPrefixedCommand(
                stand.createCommandSourceStack().withPermission(2).withSuppressedOutput(),
                "data merge entity @s {KubeJSPersistentData:{OwnerUUID:\"" + owner + "\"}}");
    }

    private static void forget(ServerPlayer holder, Entity weapon) {
        for (ServerPlayer p : holder.server.getPlayerList().getPlayers()) {
            try {
                CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
                data.getCompound("MjolnirStandLocs").remove(weapon.getStringUUID());
            } catch (ReflectiveOperationException ex) {
                return;
            }
        }
    }
}
