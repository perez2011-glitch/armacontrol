package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Palmada de trueno de Hulk: agachado y con la mano vacía, golpea a una entidad. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class ThunderClap {
    private static final String NEXT = "armacontrolClap";
    private static final int COOLDOWN = 8 * 20;

    @SubscribeEvent
    public static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()
                || !p.getMainHandItem().isEmpty()) return;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        long next = p.getPersistentData().getLong(NEXT);
        // La segunda condición evita que se quede bloqueado al cambiar de mundo
        if (now < next && next - now <= COOLDOWN) return;
        if (!ServerControl.readPowers(p).contains("hulk")) return;
        p.getPersistentData().putLong(NEXT, now + COOLDOWN);

        Vec3 look = p.getLookAngle();
        for (int i = 2; i <= 8; i += 2) {
            Vec3 spot = p.getEyePosition().add(look.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, spot.x, spot.y - 0.3, spot.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.0F, 0.8F);

        // Empuja todo lo que tengas delante, hasta 9 bloques
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(9), t -> t != p && t.isAlive())) {
            Vec3 to = other.getEyePosition().subtract(p.getEyePosition());
            if (to.length() > 9 || to.normalize().dot(look) < 0.6 || !p.hasLineOfSight(other)) continue;
            Vec3 push = to.normalize();
            other.setDeltaMovement(push.x * 1.8, 0.6, push.z * 1.8);
            other.hurtMarked = true;
            // Solo daña a monstruos; a los demás únicamente los empuja
            if (other instanceof Enemy) other.hurt(p.damageSources().playerAttack(p), 6.0F);
        }
        p.displayClientMessage(Component.literal("¡Palmada de trueno!"), true);
    }
}
