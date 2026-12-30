package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

/** El escudo de vibranium en la espalda te protege de los proyectiles que llegan por detrás. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class BackShield {
    @SubscribeEvent
    public static void attack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Entity hit = e.getSource().getDirectEntity();
        if (!(hit instanceof Projectile)) return;

        ResourceLocation id = ResourceLocation.tryParse(Config.SHIELD.get());
        if (id == null || !ForgeRegistries.ITEMS.containsKey(id)) return;
        Item shield = ForgeRegistries.ITEMS.getValue(id);
        boolean onBack = CuriosApi.getCuriosHelper().findFirstCurio(p, shield)
                .map(slot -> slot.slotContext().identifier().equals("back"))
                .orElse(false);
        if (!onBack) return;

        // Dirección del cuerpo comparada con el lado del que viene el proyectil
        Vec3 facing = Vec3.directionFromRotation(0, p.yBodyRot);
        Vec3 from = hit.position().subtract(p.position()).multiply(1, 0, 1).normalize();
        if (facing.dot(from) > -0.3) return; // de frente o de lado no protege

        e.setCanceled(true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BLOCK,
                SoundSource.PLAYERS, 1.0F, 1.4F);
        p.serverLevel().sendParticles(ParticleTypes.CRIT, hit.getX(), hit.getY(), hit.getZ(),
                10, 0.1, 0.1, 0.1, 0.2);
    }
}
