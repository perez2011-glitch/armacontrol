package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Thor se hace más fuerte durante las tormentas. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class StormPower {
    private static final String ACTIVE = "armacontrol.storm";

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)
                || p.tickCount % 40 != 0) return;

        boolean storm = p.serverLevel().isThundering()
                && p.serverLevel().canSeeSky(p.blockPosition())
                && ServerControl.readPowers(p).contains("thunder");
        if (!storm) {
            p.removeTag(ACTIVE);
            return;
        }
        if (p.addTag(ACTIVE)) {
            p.displayClientMessage(Component.literal("La tormenta te da fuerza"), true);
        }
        // Duran 5 segundos y se renuevan mientras siga la tormenta
        boost(p, MobEffects.DAMAGE_BOOST, 0);
        boost(p, MobEffects.MOVEMENT_SPEED, 0);
        boost(p, MobEffects.REGENERATION, 0);
        p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(),
                12, 0.35, 0.6, 0.35, 0.05);
    }

    private static void boost(ServerPlayer p, MobEffect effect, int level) {
        p.addEffect(new MobEffectInstance(effect, 100, level, true, false, true));
    }
}
