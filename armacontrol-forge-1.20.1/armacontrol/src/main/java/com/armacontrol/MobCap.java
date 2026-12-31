package com.armacontrol;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Habilidades extra de los mobs Capitán: bloquear, embestir, golpear con el escudo y saltar. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class MobCap {
    private static final String TAG = "armacontrol.power.captain_america";
    private static final Map<UUID, Integer> CHARGING = new HashMap<>(); // ticks que quedan de embestida

    // Solo puede usar el escudo cuando lo tiene en la mano (no mientras vuela)
    private static boolean hasShield(LivingEntity e) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(e.getMainHandItem().getItem());
        return !e.getMainHandItem().isEmpty() && id != null && id.toString().equals(Config.SHIELD.get());
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || !mob.getTags().contains(TAG)
                || !(mob.level() instanceof ServerLevel level)) return;
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive()) {
            CHARGING.remove(mob.getUUID());
            return;
        }

        Integer left = CHARGING.get(mob.getUUID());
        if (left != null) {
            level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.2, mob.getZ(), 3, 0.2, 0.1, 0.2, 0);
            if (mob.distanceTo(target) < 1.8F) { // choca con el objetivo
                target.hurt(mob.damageSources().mobAttack(mob), 7.0F);
                push(mob, target, 1.6);
                level.playSound(null, mob.blockPosition(), SoundEvents.SHIELD_BLOCK, mob.getSoundSource(), 1.5F, 0.6F);
                CHARGING.remove(mob.getUUID());
            } else if (left <= 1 || mob.horizontalCollision) {
                CHARGING.remove(mob.getUUID());
            } else {
                CHARGING.put(mob.getUUID(), left - 1);
            }
            return;
        }

        if (!hasShield(mob) || !mob.onGround() || !mob.hasLineOfSight(target)) return;
        int time = mob.tickCount + mob.getId();
        float distance = mob.distanceTo(target);
        Vec3 way = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();

        if (time % 100 == 30 && distance > 3 && distance < 10) { // embestida
            mob.setDeltaMovement(way.scale(1.3).add(0, 0.25, 0));
            mob.hasImpulse = true;
            CHARGING.put(mob.getUUID(), 14);
            level.playSound(null, mob.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, mob.getSoundSource(), 1.0F, 0.7F);
        } else if (time % 40 == 10 && target.getY() > mob.getY() + 1.5 && distance < 8) { // salto
            mob.setDeltaMovement(way.scale(0.6).add(0, 0.9, 0));
            mob.hasImpulse = true;
        }
    }

    // Bloquea de frente: todos los proyectiles y la mitad de los golpes
    @SubscribeEvent
    public static void block(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof Mob mob) || mob.level().isClientSide || !mob.getTags().contains(TAG)
                || !hasShield(mob) || e.getSource().is(DamageTypeTags.BYPASSES_SHIELD)) return;
        Entity hit = e.getSource().getDirectEntity();
        if (hit == null) return;
        Vec3 from = hit.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
        if (Vec3.directionFromRotation(0, mob.yBodyRot).dot(from) < 0.3) return; // por la espalda no
        if (!(hit instanceof Projectile) && mob.getRandom().nextBoolean()) return;

        e.setCanceled(true);
        mob.playSound(SoundEvents.SHIELD_BLOCK, 1.0F, 1.2F);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CRIT, mob.getX(), mob.getY() + 1.2, mob.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
        }
    }

    // Sus golpes con el escudo empujan más
    @SubscribeEvent
    public static void bash(LivingHurtEvent e) {
        if (!(e.getSource().getDirectEntity() instanceof Mob mob) || !mob.getTags().contains(TAG)
                || !hasShield(mob)) return;
        e.setAmount(e.getAmount() + 3);
        push(mob, e.getEntity(), 0.6);
    }

    private static void push(Mob mob, LivingEntity target, double force) {
        Vec3 away = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
        target.push(away.x * force, 0.35, away.z * force);
        target.hurtMarked = true;
    }
}
