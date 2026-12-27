package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.ThorSuit;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT)
public class SuitKeyHandler {
    private static boolean wasDown;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // Se lee la tecla de Powerborne, así respeta el botón que le hayas puesto
        boolean down = false;
        for (KeyMapping key : mc.options.keyMappings) {
            if (key.getName().equals("key.powerborne.switch_mode")) down = key.isDown();
        }
        if (down && !wasDown && mc.screen == null) ThorSuit.CHANNEL.sendToServer(new ThorSuit.Change());
        wasDown = down;
    }
}
