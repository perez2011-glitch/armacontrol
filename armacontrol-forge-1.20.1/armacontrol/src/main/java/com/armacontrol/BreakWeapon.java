package com.armacontrol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Hulk, Sentry, The Void y Superman rompen el Mjolnir o la Stormbreaker: 3 golpes agachado. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class BreakWeapon {
    private record Hits(UUID target, int count, long time) {}

    private static final Map<UUID, Hits> HITS = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        Entity clicked = e.getTarget();
        Entity root = clicked.getVehicle() != null ? clicked.getVehicle() : clicked;
        if (!(root instanceof ArmorStand stand) || stand.getTags().contains("powerborne.fresh")
                || !(stand.getTags().contains("powerborne.mjolnir")
                || stand.getTags().contains("powerborne.stormbreaker"))) return; // el del cráter no se rompe

        String powers = ServerControl.readPowers(p);
        if (!powers.contains("hulk") && !powers.contains("sentry,") && !powers.contains("sentry]")
                && !powers.contains("void") && !powers.contains("superman")) return;
        e.setCanceled(true);

        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Hits last = HITS.get(p.getUUID());
        // Los golpes deben ir seguidos (menos de 3 segundos) y a la misma arma
        int count = last != null && last.target().equals(stand.getUUID()) && now - last.time() < 60
                ? last.count() + 1 : 1;
        HITS.put(p.getUUID(), new Hits(stand.getUUID(), count, now));

        ItemStack weapon = stand.getMainHandItem();
        if (!weapon.isEmpty()) {
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, weapon.copy()),
                    stand.getX(), stand.getY() + 0.6, stand.getZ(), count * 12, 0.2, 0.2, 0.2, 0.15);
        }
        if (count < 3) {
            level.playSound(null, stand.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
                    0.8F, 0.6F + count * 0.3F);
            p.displayClientMessage(Component.literal("El arma se agrieta: " + count + "/3"), true);
            return;
        }

        HITS.remove(p.getUUID());
        for (Entity rider : new ArrayList<>(stand.getPassengers())) rider.discard();
        stand.discard();
        stand.spawnAtLocation(new ItemStack(Items.IRON_INGOT, 3)); // restos
        level.playSound(null, stand.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 2.0F, 0.5F);
        level.playSound(null, stand.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                SoundSource.PLAYERS, 2.0F, 1.0F);
        level.sendParticles(ParticleTypes.EXPLOSION, stand.getX(), stand.getY() + 0.6, stand.getZ(),
                6, 0.5, 0.4, 0.5, 0);
        p.displayClientMessage(Component.literal("Has destruido el arma"), true);
    }
}
