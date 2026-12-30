package com.armacontrol;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Aterrizaje de superhéroe: caer desde alto crea una onda de choque. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class HeroLanding {
    private static final float MIN_HEIGHT = 8;

    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
    public static void fall(LivingFallEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getDistance() < MIN_HEIGHT) return;
        String powers = ServerControl.readPowers(p);
        if (!powers.contains("thunder") && !powers.contains("sentry") && !powers.contains("superman")
                && !powers.contains("hulk")) return;

        e.setDamageMultiplier(0); // el héroe no se hace daño
        ServerLevel level = p.serverLevel();
        // Cuanto más alta la caída, más grande la onda (máximo 8 bloques)
        double radius = Math.min(8, 3 + e.getDistance() / 8);

        BlockState ground = level.getBlockState(p.blockPosition().below());
        if (!ground.isAir()) {
            // Anillo de escombros; no rompe ningún bloque
            for (int i = 0; i < 40; i++) {
                double angle = i * Math.PI * 2 / 40;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                        p.getX() + Math.cos(angle) * radius * 0.6, p.getY() + 0.2,
                        p.getZ() + Math.sin(angle) * radius * 0.6, 8, 0.3, 0.2, 0.3, 0.2);
            }
        }
        level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.5, p.getZ(), 4, 1, 0.2, 1, 0);
        level.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.0F, 0.6F);

        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(radius, 2, radius), t -> t != p && t.isAlive())) {
            Vec3 away = other.position().subtract(p.position()).normalize();
            other.setDeltaMovement(away.x * 1.2, 0.6, away.z * 1.2);
            other.hurtMarked = true;
            // Solo daña a monstruos: amigos, mascotas y aldeanos solo salen empujados
            if (other instanceof Enemy) other.hurt(p.damageSources().playerAttack(p), 8.0F);
        }
    }
}
