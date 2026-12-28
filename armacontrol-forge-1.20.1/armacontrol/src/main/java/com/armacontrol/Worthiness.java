package com.armacontrol;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Perder y recuperar la dignidad. Solo para quien tiene los poderes de Thor. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Worthiness {
    private static final int VILLAGERS_TO_FALL = 50, ILLAGERS_FOR_MIRACLE = 5, FALL_TICKS = 15;
    private static final String VILLAGERS = "villagers", ILLAGERS = "illagers", UNWORTHY = "unworthy";

    private static class Miracle {
        ArmorStand hammer; int ticks;
    }

    private static final Map<UUID, Miracle> MIRACLES = new HashMap<>();

    // Datos que sobreviven a la muerte del jugador
    private static CompoundTag data(ServerPlayer p) {
        CompoundTag persisted = p.getPersistentData().getCompound("PlayerPersisted");
        p.getPersistentData().put("PlayerPersisted", persisted);
        CompoundTag mine = persisted.getCompound(ArmaControl.MODID);
        persisted.put(ArmaControl.MODID, mine);
        return mine;
    }

    private static boolean isThor(ServerPlayer p) {
        String powers = ServerControl.readPowers(p);
        return powers.contains("thor") || powers.contains("thunder");
    }

    private static Advancement find(ServerPlayer p, String namespace, String path) {
        return p.server.getAdvancements().getAdvancement(new ResourceLocation(namespace, path));
    }

    private static boolean done(ServerPlayer p, Advancement a) {
        return a != null && p.getAdvancements().getOrStartProgress(a).isDone();
    }

    private static void set(ServerPlayer p, String namespace, String path, boolean give) {
        Advancement a = find(p, namespace, path);
        if (a == null) return;
        AdvancementProgress progress = p.getAdvancements().getOrStartProgress(a);
        List<String> criteria = new ArrayList<>();
        (give ? progress.getRemainingCriteria() : progress.getCompletedCriteria()).forEach(criteria::add);
        for (String c : criteria) {
            if (give) p.getAdvancements().award(a, c);
            else p.getAdvancements().revoke(a, c);
        }
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        if (e.getEntity() instanceof Villager) {
            if (!done(p, find(p, "powerborne", "worthiness/worthy")) || !isThor(p)) return;
            int count = data(p).getInt(VILLAGERS) + 1;
            data(p).putInt(VILLAGERS, count);
            if (count >= VILLAGERS_TO_FALL) fall(p);
        } else if (e.getEntity() instanceof AbstractIllager && data(p).getBoolean(UNWORTHY)) {
            data(p).putInt(ILLAGERS, data(p).getInt(ILLAGERS) + 1);
        }
    }

    private static void fall(ServerPlayer p) {
        data(p).putBoolean(UNWORTHY, true);
        data(p).putInt(VILLAGERS, 0);
        data(p).putInt(ILLAGERS, 0);
        // Se recuerda qué logros tenía para devolvérselos al redimirse
        data(p).putBoolean("hadHero", done(p, find(p, "powerborne", "worthiness/hero_of_the_village")));
        data(p).putBoolean("hadKiller", done(p, find(p, "powerborne", "worthiness/hostile_killer")));
        set(p, "powerborne", "worthiness/worthy", false);
        // Sin esto Powerborne te devolvería la dignidad a los 2 segundos
        set(p, "powerborne", "worthiness/hero_of_the_village", false);
        set(p, "powerborne", "worthiness/hostile_killer", false);
        set(p, ArmaControl.MODID, "the_most_worthy", false);
        set(p, ArmaControl.MODID, "unworthy", false);
        set(p, ArmaControl.MODID, "unworthy", true);
        p.sendSystemMessage(Component.literal("Ya no eres digno."));
    }

    private static void restore(ServerPlayer p) {
        data(p).putBoolean(UNWORTHY, false);
        data(p).putInt(ILLAGERS, 0);
        data(p).putInt(VILLAGERS, 0);
        set(p, "powerborne", "worthiness/worthy", true);
        if (data(p).getBoolean("hadHero")) set(p, "powerborne", "worthiness/hero_of_the_village", true);
        if (data(p).getBoolean("hadKiller")) set(p, "powerborne", "worthiness/hostile_killer", true);
        set(p, ArmaControl.MODID, "the_most_worthy", true);
    }

    @SubscribeEvent
    public static void attack(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && MIRACLES.containsKey(p.getUUID())
                && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
    }

    // A punto de morir después de luchar contra illagers: el Mjolnir cae sobre ti
    @SubscribeEvent
    public static void damage(LivingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || MIRACLES.containsKey(p.getUUID())) return;
        if (e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (!data(p).getBoolean(UNWORTHY) || data(p).getInt(ILLAGERS) < ILLAGERS_FOR_MIRACLE) return;
        if (p.getHealth() - e.getAmount() > 4 || !isThor(p)) return;

        ArmorStand nearest = null;
        for (ArmorStand st : ServerControl.STANDS) {
            if (st.isRemoved() || st.level() != p.level() || !st.getTags().contains("powerborne.mjolnir")
                    || st.getTags().contains("powerborne.fresh") || st.getMainHandItem().isEmpty()) continue;
            if (nearest == null || st.distanceToSqr(p) < nearest.distanceToSqr(p)) nearest = st;
        }
        if (nearest == null) return;
        ServerControl.STANDS.remove(nearest);
        Miracle m = new Miracle();
        m.hammer = nearest;
        MIRACLES.put(p.getUUID(), m);
        nearest.setNoGravity(true);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = e.getServer();
        for (UUID id : new ArrayList<>(MIRACLES.keySet())) {
            Miracle m = MIRACLES.get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || m.hammer.isRemoved() || p.level() != m.hammer.level()) {
                MIRACLES.remove(id);
                if (!m.hammer.isRemoved()) ServerControl.STANDS.add(m.hammer);
                continue;
            }
            double height = 24.0 * (FALL_TICKS - ++m.ticks) / FALL_TICKS;
            m.hammer.setPos(p.getX(), p.getY() + Math.max(0, height), p.getZ());
            p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, m.hammer.getX(), m.hammer.getY(),
                    m.hammer.getZ(), 12, 0.3, 0.5, 0.3, 0.1);
            if (m.ticks >= FALL_TICKS) {
                MIRACLES.remove(id);
                arrive(p, m.hammer);
            }
        }

        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!data(p).getBoolean(UNWORTHY)) continue;
            // Solo un acto de valentía devuelve la dignidad: el milagro o ganar una raid
            if (p.hasEffect(MobEffects.HERO_OF_THE_VILLAGE) && isThor(p)) {
                restore(p);
            } else if (done(p, find(p, "powerborne", "worthiness/worthy"))) {
                set(p, "powerborne", "worthiness/worthy", false);
                set(p, "powerborne", "worthiness/hero_of_the_village", false);
            }
        }
    }

    private static void arrive(ServerPlayer p, ArmorStand hammer) {
        ServerLevel level = p.serverLevel();
        restore(p); // primero la dignidad, para que no lo suelte
        ItemStack item = hammer.getMainHandItem().copy();
        for (Entity rider : new ArrayList<>(hammer.getPassengers())) rider.discard();
        hammer.discard();

        ItemStack held = p.getMainHandItem().copy();
        p.setItemInHand(InteractionHand.MAIN_HAND, item);
        if (!held.isEmpty() && !p.getInventory().add(held)) p.drop(held, false);

        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(p.position());
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.5, p.getZ(), 12, 3, 0.3, 3, 0);
        level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 3.0F, 0.8F);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(9))) {
            if (other == p || other instanceof ArmorStand) continue;
            other.knockback(3.0, p.getX() - other.getX(), p.getZ() - other.getZ());
            other.hurtMarked = true;
        }

        p.setHealth(p.getMaxHealth());
        p.getFoodData().eat(20, 1.0F);
        p.clearFire();
        command(p, "powerborne set_property @s energy_bar_lightning 200");
        command(p, "powerborne set_property @s god_mode_cooldown 0");
        // La energía se sincroniza antes de poder encender el god mode
        server(p).tell(new net.minecraft.server.TickTask(server(p).getTickCount() + 5, () -> godMode(p)));
    }

    private static MinecraftServer server(ServerPlayer p) {
        return p.server;
    }

    private static void command(ServerPlayer p, String text) {
        p.server.getCommands().performPrefixedCommand(
                p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), text);
    }

    // Enciende la habilidad god mode de Powerborne; si no se puede, da efectos parecidos
    private static void godMode(ServerPlayer p) {
        try {
            Class<?> util = Class.forName("net.threetag.palladium.power.ability.AbilityUtil");
            for (Method get : util.getMethods()) {
                Class<?>[] args = get.getParameterTypes();
                if (args.length != 3 || args[1] != ResourceLocation.class || args[2] != String.class
                        || !args[0].isInstance(p)) continue;
                Object ability = get.invoke(null, p, new ResourceLocation("powerborne", "god_of_thunder"), "god_mode");
                if (ability == null) continue;
                for (Method start : ability.getClass().getMethods()) {
                    if (!start.getName().equals("startActivationTimer")) continue;
                    if (start.getParameterCount() == 2) start.invoke(ability, p, 1200);
                    else if (start.getParameterCount() == 1) start.invoke(ability, 1200);
                    else continue;
                    return;
                }
            }
        } catch (ReflectiveOperationException | IllegalArgumentException ex) {
            if (Config.DEBUG.get()) p.sendSystemMessage(Component.literal("[armacontrol] god mode: " + ex));
        }
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1200, 2));
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 1200, 1));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 1200, 1));
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 1200, 1));
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        MIRACLES.clear();
    }
}
