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
    // Puntos {x, y} de cada grieta: solo sobre el metal gris de cada icono
    private static final int[][] HAMMER_1 = {{10, 1}, {10, 2}, {11, 3}, {11, 4}, {12, 5}, {11, 6}, {11, 7}};
    private static final int[][] HAMMER_2 = {{8, 3}, {8, 4}, {9, 4}, {9, 5}, {13, 5}, {14, 6}, {14, 7},
            {12, 8}, {11, 9}};
    private static final int[][] AXE_1 = {{9, 0}, {9, 1}, {8, 2}, {7, 3}, {7, 4}, {6, 5}, {5, 6}};
    private static final int[][] AXE_2 = {{6, 2}, {5, 3}, {5, 4}, {11, 7}, {12, 8}, {12, 9}, {13, 10},
            {13, 11}, {14, 8}};

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent e) {
        for (String name : new String[] {"mjolnir", "stormbreaker"}) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("powerborne", name));
            if (item == null) continue;
            boolean hammer = name.equals("mjolnir");
            e.register(item, (graphics, font, stack, x, y) -> draw(graphics, stack, x, y,
                    hammer ? HAMMER_1 : AXE_1, hammer ? HAMMER_2 : AXE_2));
        }
    }

    private static boolean draw(GuiGraphics g, ItemStack stack, int x, int y, int[][] first, int[][] second) {
        int cracks = 0;
        if (stack.hasTag()) {
            // El reparado con Uru conserva las grietas solo como adorno
            cracks = stack.getTag().getBoolean("acRepaired") ? 2 : stack.getTag().getInt("acCracks");
        }
        if (cracks <= 0) return false;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200); // por encima del icono
        for (int[] p : first) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, 0xFF101015);
        if (cracks > 1) {
            for (int[] p : second) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, 0xFF101015);
        }
        g.pose().popPose();
        return false;
    }
}
