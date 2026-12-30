package com.armacontrol;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Agachado y con la Stormbreaker, romper un tronco tala el árbol entero. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class TreeChop {
    private static final int MAX_LOGS = 150;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void chop(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !p.isShiftKeyDown()
                || !e.getState().is(BlockTags.LOGS)) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(p.getMainHandItem().getItem());
        if (id == null || !id.toString().equals("powerborne:stormbreaker")) return;

        ServerLevel level = p.serverLevel();
        BlockPos start = e.getPos();
        List<BlockPos> logs = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        next.add(start);
        seen.add(start);
        boolean natural = false; // solo árboles con hojas naturales, para no tumbar casas

        while (!next.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos pos = next.poll();
            logs.add(pos);
            for (BlockPos around : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
                BlockState state = level.getBlockState(around);
                if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
                    natural = true;
                }
                BlockPos copy = around.immutable();
                if (state.is(BlockTags.LOGS) && seen.add(copy)) next.add(copy);
            }
        }
        if (!natural) return;

        for (BlockPos pos : logs) {
            // El primero lo rompe el propio juego
            if (!pos.equals(start) && level.mayInteract(p, pos)) level.destroyBlock(pos, !p.isCreative(), p);
        }
        level.playSound(null, start, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.4F, 1.6F);
    }
}
