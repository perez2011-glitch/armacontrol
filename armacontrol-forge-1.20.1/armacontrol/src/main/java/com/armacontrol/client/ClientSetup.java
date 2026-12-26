package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.armacontrol.Config;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;

@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ClientSetup {
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            ResourceLocation id = ResourceLocation.tryParse(Config.SHIELD.get());
            if (id == null || !ForgeRegistries.ITEMS.containsKey(id)) return;
            Item shield = ForgeRegistries.ITEMS.getValue(id);
            CuriosRendererRegistry.register(shield, ShieldRenderer::new);
        });
    }
}
