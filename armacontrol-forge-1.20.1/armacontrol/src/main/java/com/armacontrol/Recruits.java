package com.armacontrol;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Reclutas con poderes: te siguen, no atacan solos y pelean contra quien tú golpees. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Recruits {
    public static final String[] POWERS = {
            "captain_america", "god_of_thunder", "sentry", "spiderman", "hulk", "superman"};
    private static final String RECRUIT = "armacontrol.recruit", OWNER = "armacontrol.owner.",
            ANGRY = "armacontrol.angry";
    private static final int LIMIT = 6;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArmaControl.MODID, "recruits"), () -> "1", "1"::equals, "1"::equals);

    /** power = posición en POWERS, o -1 para despedir a todos. */
    public record Order(int power) {}

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Setup {
        @SubscribeEvent
        public static void setup(FMLCommonSetupEvent e) {
            e.enqueueWork(() -> {
                CHANNEL.registerMessage(0, Order.class, (m, b) -> b.writeVarInt(m.power + 1),
                        b -> new Order(b.readVarInt() - 1), (m, c) -> {
                            c.get().enqueueWork(() -> order(c.get().getSender(), m.power));
                            c.get().setPacketHandled(true);
                        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            });
        }
    }

    private static List<Mob> recruitsOf(ServerPlayer p) {
        List<Mob> found = new ArrayList<>();
        for (Entity entity : p.serverLevel().getAllEntities()) {
            if (entity instanceof Mob mob && mob.isAlive() && isOwner(mob, p.getUUID())) found.add(mob);
        }
        return found;
    }

    private static boolean isOwner(Entity mob, UUID player) {
        return mob.getTags().contains(OWNER + player);
    }

    private static UUID ownerOf(Entity mob) {
        if (!mob.getTags().contains(RECRUIT)) return null;
        for (String tag : mob.getTags()) {
            if (tag.startsWith(OWNER)) return UUID.fromString(tag.substring(OWNER.length()));
        }
        return null;
    }

    private static void order(ServerPlayer p, int power) {
        if (p == null || !p.isAlive() || power >= POWERS.length) return;
        List<Mob> mine = recruitsOf(p);
        if (power < 0) {
            mine.forEach(Mob::discard);
            p.displayClientMessage(Component.literal("Has despedido a tus reclutas"), true);
            return;
        }
        if (mine.size() >= LIMIT) {
            p.displayClientMessage(Component.literal("Ya tienes " + LIMIT + " reclutas"), true);
            return;
        }

        ServerLevel level = p.serverLevel();
        // Husk: es como un zombie pero no se quema con el sol
        Husk mob = EntityType.HUSK.create(level);
        if (mob == null) return;
        Vec3 side = Vec3.directionFromRotation(0, p.getYRot() + 90).scale(1.5);
        mob.moveTo(p.getX() + side.x, p.getY(), p.getZ() + side.z, p.getYRot(), 0);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.MOB_SUMMONED, null, null);
        mob.setBaby(false);
        mob.stopRiding(); // a veces aparecen montados en una gallina
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.setItemSlot(slot, ItemStack.EMPTY);
        mob.addTag("armacontrol.rolled"); // para que no le toque otro poder al azar
        mob.addTag(RECRUIT);
        mob.addTag(OWNER + p.getUUID());
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        if (!level.addFreshEntity(mob)) return;
        MobPowers.give(mob, POWERS[power]);
        level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 1, mob.getZ(), 25, 0.3, 0.6, 0.3, 0.02);
        if (mob.isRemoved()) {
            p.displayClientMessage(Component.literal("No se puede reclutar en dificultad pacífica"), true);
        }
    }

    // También al volver a cargar el mundo: se quitan sus ganas de atacar y aprende a seguirte
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof Mob mob)
                || !mob.getTags().contains(RECRUIT)) return;
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.goalSelector.addGoal(3, new Follow(mob));
    }

    private static class Follow extends Goal {
        private final Mob mob;

        Follow(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private Entity owner() {
            UUID id = ownerOf(mob);
            return id == null ? null : ((ServerLevel) mob.level()).getPlayerByUUID(id);
        }

        @Override
        public boolean canUse() {
            Entity owner = owner();
            return owner != null && mob.getTarget() == null && mob.distanceTo(owner) > 5;
        }

        @Override
        public void tick() {
            Entity owner = owner();
            if (owner == null) return;
            mob.getLookControl().setLookAt(owner);
            if (mob.distanceTo(owner) > 24) {
                mob.teleportTo(owner.getX(), owner.getY(), owner.getZ()); // no se queda atrás
            } else if (mob.tickCount % 10 == 0) {
                mob.getNavigation().moveTo(owner, 1.2);
            }
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    // No se hacen daño entre ellos
    @SubscribeEvent
    public static void friendly(LivingAttackEvent e) {
        Entity attacker = e.getSource().getEntity();
        if (attacker == null) return;
        UUID a = ownerOf(attacker), b = ownerOf(e.getEntity());
        if (a != null && a.equals(b)) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent e) {
        LivingEntity victim = e.getEntity();
        Entity attacker = e.getSource().getEntity();
        if (attacker instanceof ServerPlayer p) {
            if (isOwner(victim, p.getUUID()) && victim instanceof Mob mob) {
                mob.addTag(ANGRY); // le pegaste: se defiende
                mob.setTarget(p);
            } else if (victim != p) {
                for (Mob mob : recruitsOf(p)) {
                    if (mob == victim) continue;
                    mob.removeTag(ANGRY);
                    mob.setTarget(victim);
                }
            }
        } else if (ownerOf(victim) != null && victim instanceof Mob mob
                && attacker instanceof LivingEntity enemy && mob.getTarget() == null
                && !isOwner(victim, enemy.getUUID())) {
            mob.setTarget(enemy);
        }
    }

    // Nunca eligen a su dueño como objetivo si no les ha pegado
    @SubscribeEvent
    public static void target(LivingChangeTargetEvent e) {
        LivingEntity next = e.getNewTarget();
        if (next == null || !isOwner(e.getEntity(), next.getUUID())) return;
        if (!e.getEntity().getTags().contains(ANGRY)) e.setCanceled(true);
    }
}
