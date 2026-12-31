package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Ambiente del futuro: niebla rojiza y ceniza en el aire. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT)
public class FutureSky {
    private static boolean inFuture() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension().location().toString().equals("armacontrol:futuro");
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor e) {
        if (!inFuture()) return;
        e.setRed(0.38F);
        e.setGreen(0.20F);
        e.setBlue(0.14F);
    }

    @SubscribeEvent
    public static void ash(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.END || mc.player == null || mc.isPaused() || !inFuture()) return;
        RandomSource random = mc.level.random;
        for (int i = 0; i < 12; i++) {
            mc.level.addParticle(i % 3 == 0 ? ParticleTypes.WHITE_ASH : ParticleTypes.ASH,
                    mc.player.getX() + random.nextDouble() * 24 - 12,
                    mc.player.getY() + random.nextDouble() * 10 - 2,
                    mc.player.getZ() + random.nextDouble() * 24 - 12, 0, 0, 0);
        }
    }
}
