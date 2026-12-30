package com.armacontrol;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Sentido arácnido: avisa cuando un mob cercano te tiene como objetivo. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class SpiderSense {
    private static final String ACTIVE = "armacontrol.sensing";

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)
                || p.tickCount % 20 != 0) return;

        List<Mob> danger = p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12),
                m -> m.isAlive() && m.getTarget() == p);
        if (danger.isEmpty()) {
            p.removeTag(ACTIVE);
            return;
        }
        if (!ServerControl.readPowers(p).contains("spider")) return;

        // Los enemigos brillan para que veas dónde están, aunque sea detrás de una pared
        for (Mob mob : danger) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 30, 0, false, false));
        }
        // El sonido y el aviso solo suenan al empezar el peligro
        if (p.addTag(ACTIVE)) {
            p.displayClientMessage(Component.literal("¡Sentido arácnido!"), true);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 1.0F, 1.8F);
        }
    }
}
