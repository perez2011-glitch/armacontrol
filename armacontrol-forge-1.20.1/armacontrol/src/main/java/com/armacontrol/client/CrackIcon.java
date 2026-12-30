package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Dibuja las grietas sobre el icono del arma en el inventario. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class CrackIcon {
    // Puntos {x, y} de cada grieta dentro del icono de 16x16
    private static final int[][] FIRST = {{4, 3}, {5, 4}, {5, 5}, {6, 6}, {7, 6}, {8, 7}, {8, 8}};
    private static final int[][] SECOND = {{12, 3}, {11, 4}, {10, 4}, {9, 5}, {9, 6}, {6, 9}, {6, 10},
            {5, 11}, {9, 9}, {10, 10}, {11, 10}, {4, 7}, {3, 8}};

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent e) {
        for (String name : new String[] {"mjolnir", "stormbreaker"}) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("powerborne", name));
            if (item == null) continue;
            e.register(item, (graphics, font, stack, x, y) -> draw(graphics, stack, x, y));
        }
    }

    private static boolean draw(GuiGraphics g, ItemStack stack, int x, int y) {
        int cracks = 0;
        if (stack.hasTag()) {
            // El reparado con Uru conserva las grietas solo como adorno
            cracks = stack.getTag().getBoolean("acRepaired") ? 2 : stack.getTag().getInt("acCracks");
        }
        if (cracks <= 0) return false;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200); // por encima del icono
        for (int[] p : FIRST) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, 0xFF101015);
        if (cracks > 1) {
            for (int[] p : SECOND) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, 0xFF101015);
        }
        g.pose().popPose();
        return false;
    }
}
