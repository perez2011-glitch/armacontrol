package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Carga con escudo: correr con el escudo de vibranium en la mano embiste a los monstruos. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class ShieldCharge {
    private static boolean isShield(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals(Config.SHIELD.get());
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || !p.isSprinting()) return;
        ItemStack shield = isShield(p.getMainHandItem()) ? p.getMainHandItem() : p.getOffhandItem();
        if (!isShield(shield) || p.getCooldowns().isOnCooldown(shield.getItem())) return;

        Vec3 forward = Vec3.directionFromRotation(0, p.getYRot());
        boolean hit = false;
        for (LivingEntity other : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().move(forward).inflate(0.5), t -> t != p && t.isAlive() && t instanceof Enemy)) {
            other.hurt(p.damageSources().playerAttack(p), 6.0F);
            other.setDeltaMovement(forward.x * 1.6, 0.5, forward.z * 1.6);
            other.hurtMarked = true;
            p.serverLevel().sendParticles(ParticleTypes.CRIT, other.getX(), other.getY() + 1, other.getZ(),
                    15, 0.3, 0.3, 0.3, 0.2);
            hit = true;
        }
        if (!hit) return;
        // El tiempo de espera solo empieza cuando golpeas algo
        p.getCooldowns().addCooldown(shield.getItem(), 30);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.5F, 0.6F);
    }
}
