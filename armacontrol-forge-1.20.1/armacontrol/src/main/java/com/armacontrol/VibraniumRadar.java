package com.armacontrol;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Radar de vibranium: agáchate y haz clic derecho con una brújula. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class VibraniumRadar {
    private static final int RADIUS = 128;

    @SubscribeEvent
    public static void use(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()
                || !e.getItemStack().is(Items.COMPASS) || p.getCooldowns().isOnCooldown(Items.COMPASS)) return;
        p.getCooldowns().addCooldown(Items.COMPASS, 60);

        ServerLevel level = p.serverLevel();
        BlockPos center = p.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        // Se revisa por secciones de 16x16x16 y se saltan las que no tienen vibranium (así no hay tirones)
        for (int cx = (center.getX() - RADIUS) >> 4; cx <= (center.getX() + RADIUS) >> 4; cx++) {
            for (int cz = (center.getZ() - RADIUS) >> 4; cz <= (center.getZ() + RADIUS) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz); // solo zonas cargadas
                if (chunk == null) continue;
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (!sections[i].maybeHas(state -> isVibranium(state.getBlock()))) continue;
                    int baseY = level.getMinBuildHeight() + i * 16;
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                if (!isVibranium(sections[i].getBlockState(x, y, z).getBlock())) continue;
                                BlockPos pos = new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z);
                                double distance = pos.distSqr(center);
                                if (distance <= (double) RADIUS * RADIUS && distance < bestDistance) {
                                    bestDistance = distance;
                                    best = pos;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (best == null) {
            p.displayClientMessage(Component.literal("No hay vibranium cerca"), true);
            return;
        }
        int up = best.getY() - center.getY();
        p.displayClientMessage(Component.literal("Vibranium a " + (int) Math.sqrt(bestDistance) + " bloques ("
                + (up > 0 ? up + " arriba)" : up < 0 ? -up + " abajo)" : "a tu altura)")), true);

        // Rastro de chispas que apunta hacia el mineral
        Vec3 eyes = p.getEyePosition();
        Vec3 way = Vec3.atCenterOf(best).subtract(eyes).normalize();
        for (int i = 2; i <= 12; i++) {
            Vec3 point = eyes.add(way.scale(i * 0.4));
            level.sendParticles(p, ParticleTypes.END_ROD, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, center, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.5F);
    }

    private static boolean isVibranium(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null) return false;
        String name = id.toString();
        return name.equals(Config.ORE.get()) || name.equals(Config.DEEP_ORE.get());
    }
}
