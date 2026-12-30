package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Choque de armas: Mjolnir o Stormbreaker contra el escudo de vibranium. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Clash {
    private static final String LAST = "armacontrolClash";

    private static boolean is(ItemStack stack, String name) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals("powerborne:" + name);
    }

    // El golpe viene de un martillo o hacha: en la mano o lanzado
    private static boolean heavyWeapon(Entity direct) {
        if (direct == null) return false;
        if (direct.getTags().contains("powerborne.mjolnir_projectile")
                || direct.getTags().contains("powerborne.stormbreaker_projectile")) return true;
        return direct instanceof LivingEntity living
                && (is(living.getMainHandItem(), "mjolnir") || is(living.getMainHandItem(), "stormbreaker"));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof Player blocker) || !(blocker.level() instanceof ServerLevel level)) return;
        boolean shield = is(blocker.getMainHandItem(), "vibranium_shield")
                || is(blocker.getOffhandItem(), "vibranium_shield");
        // Para cubrirse: bloquear con clic derecho o agacharse con el escudo en la mano
        if (!shield || !(blocker.isBlocking() || blocker.isShiftKeyDown())
                || !heavyWeapon(e.getSource().getDirectEntity())) return;

        e.setCanceled(true); // el vibranium absorbe el golpe
        long now = level.getGameTime();
        if (now - blocker.getPersistentData().getLong(LAST) < 100) return; // una onda cada 5 segundos
        blocker.getPersistentData().putLong(LAST, now);

        double x = blocker.getX(), y = blocker.getY() + 1, z = blocker.getZ();
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 120, 1.5, 0.8, 1.5, 0.6);
        level.sendParticles(ParticleTypes.FLASH, x, y, z, 1, 0, 0, 0, 0);
        level.playSound(null, blocker.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 3.0F, 0.5F);
        level.playSound(null, blocker.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                SoundSource.PLAYERS, 2.0F, 1.3F);

        // Empuja a todos los de alrededor, sin romper bloques
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class,
                blocker.getBoundingBox().inflate(8))) {
            if (other == blocker || !other.isAlive()) continue;
            Vec3 away = other.position().subtract(blocker.position()).normalize();
            other.hurt(level.damageSources().explosion(null, blocker), 6.0F);
            other.setDeltaMovement(away.x * 1.8, 0.8, away.z * 1.8);
            other.hurtMarked = true;
        }
    }
}
