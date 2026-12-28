package com.armacontrol;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Matar 50 aldeanos siendo digno quita la dignidad del Mjolnir. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Unworthy {
    private static final int LIMIT = 50;
    private static final String KEY = "armacontrolAldeanos";

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Villager)
                || !(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        Advancement worthy = advancement(p, "worthy");
        if (worthy == null || !p.getAdvancements().getOrStartProgress(worthy).isDone()) return;

        // PERSISTED_NBT_TAG: la cuenta no se pierde al morir
        var root = p.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        int kills = saved.getInt(KEY) + 1;

        if (kills < LIMIT) {
            p.displayClientMessage(Component.literal("Aldeanos asesinados: " + kills + "/" + LIMIT), true);
        } else {
            kills = 0;
            for (String name : new String[] {"worthy", "hero_of_the_village", "hostile_killer"}) {
                revoke(p, advancement(p, name));
            }
            p.sendSystemMessage(Component.literal("Ya no eres digno del Mjolnir."));
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                    SoundSource.PLAYERS, 2.0F, 0.6F);
        }
        saved.putInt(KEY, kills);
        root.put(Player.PERSISTED_NBT_TAG, saved);
    }

    private static Advancement advancement(ServerPlayer p, String name) {
        return p.server.getAdvancements()
                .getAdvancement(new ResourceLocation("powerborne", "worthiness/" + name));
    }

    private static void revoke(ServerPlayer p, Advancement a) {
        if (a == null) return;
        AdvancementProgress progress = p.getAdvancements().getOrStartProgress(a);
        List<String> done = new ArrayList<>();
        progress.getCompletedCriteria().forEach(done::add);
        for (String criterion : done) p.getAdvancements().revoke(a, criterion);
    }
}
