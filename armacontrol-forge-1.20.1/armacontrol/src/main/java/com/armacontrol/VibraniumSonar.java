package com.armacontrol;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Agachado + clic derecho con un lingote de vibranium: resuena hacia la mena más cercana. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class VibraniumSonar {
    private static final int RADIUS = 24;

    @SubscribeEvent
    public static void use(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(e.getItemStack().getItem());
        if (id == null || !id.toString().equals("palladium:vibranium_ingot")) return;
        if (p.getCooldowns().isOnCooldown(e.getItemStack().getItem())) return;
        p.getCooldowns().addCooldown(e.getItemStack().getItem(), 100); // 5 segundos

        ServerLevel level = p.serverLevel();
        BlockPos center = p.blockPosition(), found = null;
        double best = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-RADIUS, -RADIUS, -RADIUS),
                center.offset(RADIUS, RADIUS, RADIUS))) {
            if (!level.isLoaded(pos)) continue;
            Block block = level.getBlockState(pos).getBlock();
            if (!isVibranium(block)) continue;
            double distance = pos.distSqr(center);
            if (distance < best) {
                best = distance;
                found = pos.immutable();
            }
        }

        level.playSound(null, center, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.0F, 0.6F);
        if (found == null) {
            p.displayClientMessage(Component.literal("No resuena nada cerca"), true);
            return;
        }
        // Rastro de partículas que apunta hacia la mena
        Vec3 eyes = p.getEyePosition();
        Vec3 way = Vec3.atCenterOf(found).subtract(eyes).normalize();
        for (int i = 2; i <= 16; i++) {
            Vec3 point = eyes.add(way.scale(i * 0.4));
            level.sendParticles(p, ParticleTypes.END_ROD, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        p.displayClientMessage(Component.literal("Vibranium a " + (int) Math.sqrt(best) + " bloques"), true);
    }

    private static boolean isVibranium(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null) return false;
        String name = id.toString();
        return name.equals(Config.ORE.get()) || name.equals(Config.DEEP_ORE.get());
    }
}
