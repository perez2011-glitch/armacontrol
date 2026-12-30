package com.armacontrol;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Aterrizaje de superhéroe: cae desde alto manteniendo Shift y golpea el suelo. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Landing {
    private static final double MIN_HEIGHT = 7;
    private static final Map<UUID, Double> TOP = new HashMap<>(); // punto más alto desde que despegó
    private static final Map<UUID, Integer> LAST = new HashMap<>(); // para no repetir enseguida

    private static boolean isHero(ServerPlayer p) {
        String powers = ServerControl.readPowers(p);
        return powers.contains("thunder") || powers.contains("superman") || powers.contains("hulk")
                || powers.contains("powerborne:sentry,") || powers.contains("powerborne:sentry]")
                || powers.contains("powerborne:void");
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        UUID id = p.getUUID();
        if (p.isInWater() || p.isPassenger() || p.isSpectator() || !p.isAlive()) {
            TOP.remove(id);
            return;
        }
        if (!p.onGround()) {
            TOP.merge(id, p.getY(), Math::max);
            return;
        }
        Double top = TOP.remove(id);
        if (top == null || top - p.getY() < MIN_HEIGHT || !p.isShiftKeyDown()) return;
        int now = p.server.getTickCount();
        Integer last = LAST.get(id);
        if ((last != null && now - last < 60) || !isHero(p)) return;
        LAST.put(id, now);
        impact(p, Math.min(1.0, (top - p.getY()) / 30));
    }

    // Más alto = más fuerte. No rompe bloques
    private static void impact(ServerPlayer p, double power) {
        ServerLevel level = p.serverLevel();
        double radius = 4 + 4 * power;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(radius, 2, radius))) {
            if (target == p || (target instanceof Player other && !p.canHarmPlayer(other))) continue;
            target.hurt(p.damageSources().playerAttack(p), (float) (6 + 10 * power));
            Vec3 away = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
            target.setDeltaMovement(away.scale(0.8 + power).add(0, 0.6, 0));
            target.hurtMarked = true;
        }

        BlockState ground = level.getBlockState(p.blockPosition().below());
        if (!ground.isAir()) {
            BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
            for (int i = 0; i < 72; i++) {
                double angle = i * Math.PI / 36;
                double r = 1.5 + (i % 3) * radius / 3;
                level.sendParticles(dust, p.getX() + Math.cos(angle) * r, p.getY() + 0.1,
                        p.getZ() + Math.sin(angle) * r, 6, 0.2, 0.3, 0.2, 0.2);
            }
        }
        level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.2, p.getZ(), 8, 1.5, 0.2, 1.5, 0);
        level.playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2F, 0.6F);
    }

    // Quien aterriza así no recibe daño de caída
    @SubscribeEvent
    public static void fall(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.isShiftKeyDown()
                && e.getDistance() >= MIN_HEIGHT && isHero(p)) {
            e.setCanceled(true);
        }
    }
}
