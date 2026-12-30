package com.armacontrol;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Parar el Mjolnir o la Stormbreaker con el escudo de vibranium desata una onda expansiva. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Choque {
    private static final double RADIUS = 9;
    private static final Map<UUID, Long> LAST = new HashMap<>();

    private static boolean is(ItemStack stack, String name) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals("powerborne:" + name);
    }

    private static boolean hammer(LivingEntity e) {
        return is(e.getMainHandItem(), "mjolnir") || is(e.getMainHandItem(), "stormbreaker");
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer cap)) return;
        // Hay que cubrirse: bloqueando o agachado, con el escudo en una mano
        if (!(cap.isBlocking() || cap.isShiftKeyDown())
                || !(is(cap.getMainHandItem(), "vibranium_shield") || is(cap.getOffhandItem(), "vibranium_shield"))) {
            return;
        }
        Entity direct = e.getSource().getDirectEntity();
        Entity attacker = e.getSource().getEntity();
        if (direct == null || direct == cap) return;
        boolean thrown = direct.getTags().contains("powerborne.mjolnir_projectile")
                || direct.getTags().contains("powerborne.stormbreaker_projectile");
        boolean melee = direct == attacker && direct instanceof LivingEntity living && hammer(living);
        if (!thrown && !melee) return;

        e.setCanceled(true); // el vibranium absorbe el golpe
        ServerLevel level = cap.serverLevel();
        long now = level.getGameTime();
        Long last = LAST.get(cap.getUUID());
        if (last != null && now - last >= 0 && now - last < 160) return; // una onda cada 8 segundos
        LAST.put(cap.getUUID(), now);
        boom(level, cap);
    }

    private static void boom(ServerLevel level, ServerPlayer cap) {
        Vec3 c = cap.position().add(0, 1, 0);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 2, 0, 0, 0, 0);
        for (int ring = 2; ring <= 8; ring += 2) {
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI / 20;
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        c.x + Math.cos(a) * ring, c.y - 0.8, c.z + Math.sin(a) * ring, 2, 0.1, 0.1, 0.1, 0.02);
            }
        }
        level.playSound(null, cap.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 2.0F, 0.5F);
        level.playSound(null, cap.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.0F, 0.8F);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(cap.position());
            bolt.setVisualOnly(true); // no quema
            level.addFreshEntity(bolt);
        }
        // Todos salen volando menos quien sostiene el escudo; no rompe bloques
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, cap.getBoundingBox().inflate(RADIUS))) {
            if (other == cap || other.isSpectator() || other.distanceTo(cap) > RADIUS) continue;
            Vec3 away = other.position().subtract(cap.position()).multiply(1, 0, 1).normalize();
            other.setDeltaMovement(away.scale(1.8).add(0, 0.7, 0));
            other.hurtMarked = true;
            other.hurt(cap.damageSources().playerAttack(cap), 4.0F);
        }
    }
}
