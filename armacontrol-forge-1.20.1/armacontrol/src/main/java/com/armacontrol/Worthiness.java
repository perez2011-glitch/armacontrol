package com.armacontrol;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Perder y recuperar la dignidad. Solo afecta a quien tiene los poderes de Thor. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class Worthiness {
    private static final int VILLAGER_LIMIT = 50, PILLAGERS_NEEDED = 5;

    private static class Fall {
        ItemEntity display; ItemStack item; int ticks;
    }

    private static final Map<UUID, Fall> FALLS = new HashMap<>();

    // Datos del jugador que se conservan al morir
    private static CompoundTag data(ServerPlayer p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        return saved;
    }

    private static boolean isThor(ServerPlayer p) {
        String powers = ServerControl.readPowers(p);
        return powers.contains("thunder") || powers.contains("thor");
    }

    private static Advancement advancement(ServerPlayer p, String id) {
        return p.server.getAdvancements().getAdvancement(new ResourceLocation(id));
    }

    private static boolean has(ServerPlayer p, String id) {
        Advancement a = advancement(p, id);
        return a != null && p.getAdvancements().getOrStartProgress(a).isDone();
    }

    private static void set(ServerPlayer p, String id, boolean done) {
        Advancement a = advancement(p, id);
        if (a == null) return;
        AdvancementProgress progress = p.getAdvancements().getOrStartProgress(a);
        java.util.List<String> criteria = new java.util.ArrayList<>();
        (done ? progress.getRemainingCriteria() : progress.getCompletedCriteria()).forEach(criteria::add);
        for (String c : criteria) {
            if (done) p.getAdvancements().award(a, c);
            else p.getAdvancements().revoke(a, c);
        }
    }

    private static void command(ServerPlayer p, String text) {
        p.server.getCommands().performPrefixedCommand(
                p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), text);
    }

    private static void superpower(ServerPlayer p, String action) {
        command(p, "palladium superpower " + action + " armacontrol:furia @s");
        command(p, "superpower " + action + " armacontrol:furia @s");
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer dead) data(dead).remove("acRaiders");
        if (!(e.getSource().getEntity() instanceof ServerPlayer p)) return;
        LivingEntity victim = e.getEntity();
        CompoundTag d = data(p);
        if (victim instanceof Villager && has(p, "powerborne:worthiness/worthy") && isThor(p)) {
            int count = d.getInt("acVillagers") + 1;
            d.putInt("acVillagers", count);
            if (count >= VILLAGER_LIMIT) lose(p);
        } else if (victim instanceof Raider && d.getBoolean("acUnworthy")) {
            d.putInt("acRaiders", d.getInt("acRaiders") + 1);
        }
    }

    private static void lose(ServerPlayer p) {
        CompoundTag d = data(p);
        d.putBoolean("acUnworthy", true);
        d.remove("acVillagers");
        d.remove("acRaiders");
        // También se quitan los requisitos para que Powerborne no la devuelva sola
        set(p, "powerborne:worthiness/worthy", false);
        set(p, "powerborne:worthiness/hero_of_the_village", false);
        set(p, "powerborne:worthiness/hostile_killer", false);
        set(p, "armacontrol:the_most_worthy", false);
        set(p, "armacontrol:unworthy", true);
        p.sendSystemMessage(Component.literal("Ya no eres digno.").withStyle(ChatFormatting.DARK_RED));
    }

    private static void redeem(ServerPlayer p) {
        CompoundTag d = data(p);
        d.remove("acUnworthy");
        d.remove("acRaiders");
        d.remove("acVillagers");
        set(p, "powerborne:worthiness/worthy", true);
        set(p, "armacontrol:unworthy", true);
        set(p, "armacontrol:the_most_worthy", true);
    }

    // Forma 1: a punto de morir tras matar pillagers
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.getHealth() - e.getAmount() > 6) return;
        CompoundTag d = data(p);
        if (!d.getBoolean("acUnworthy") || d.getInt("acRaiders") < PILLAGERS_NEEDED || !isThor(p)) return;
        e.setCanceled(true);
        hammerFalls(p);
    }

    // Forma 2: ganar una raid
    @SubscribeEvent
    public static void hero(MobEffectEvent.Added e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getEffectInstance().getEffect() == MobEffects.HERO_OF_THE_VILLAGE
                && data(p).getBoolean("acUnworthy") && isThor(p)) {
            hammerFalls(p);
        }
    }

    private static void hammerFalls(ServerPlayer p) {
        redeem(p);
        p.setHealth(p.getMaxHealth());
        p.clearFire();
        p.invulnerableTime = 60;
        ServerLevel level = p.serverLevel();

        ArmorStand best = null;
        for (ArmorStand st : ServerControl.STANDS) {
            if (!st.isRemoved() && st.level() == level && st.getTags().contains("powerborne.mjolnir")
                    && !st.getMainHandItem().isEmpty()
                    && (best == null || st.distanceTo(p) < best.distanceTo(p))) {
                best = st;
            }
        }
        Fall fall = new Fall();
        fall.item = best == null ? ItemStack.EMPTY : best.getMainHandItem().copy();
        if (best != null) {
            for (Entity rider : new java.util.ArrayList<>(best.getPassengers())) rider.discard();
            best.discard();
            ServerControl.STANDS.remove(best);
            fall.display = new ItemEntity(level, p.getX(), p.getY() + 25, p.getZ(), fall.item.copy(), 0, 0, 0);
            fall.display.setNeverPickUp();
            fall.display.setNoGravity(true);
            fall.display.noPhysics = true;
            fall.display.addTag("armacontrol.temp");
            level.addFreshEntity(fall.display);
        }
        FALLS.put(p.getUUID(), fall);
    }

    private static void impact(ServerPlayer p, Fall fall) {
        ServerLevel level = p.serverLevel();
        if (fall.display != null) fall.display.discard();
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(p.position());
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(8))) {
            if (other == p) continue;
            other.knockback(2.5, p.getX() - other.getX(), p.getZ() - other.getZ());
            other.hurtMarked = true;
        }
        if (!fall.item.isEmpty()) {
            if (p.getMainHandItem().isEmpty()) {
                p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, fall.item);
            } else if (!p.getInventory().add(fall.item)) {
                p.drop(fall.item, false);
            }
        }
        p.setHealth(p.getMaxHealth());
        command(p, "powerborne set_property @s energy_bar_lightning 200");
        superpower(p, "add");
        data(p).putLong("acFuriaEnd", p.server.overworld().getGameTime() + 1200); // 60 segundos
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = e.getServer();
        for (UUID id : new java.util.ArrayList<>(FALLS.keySet())) {
            Fall fall = FALLS.get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue; // cae cuando vuelva a entrar
            if (fall.display != null && ++fall.ticks < 12) {
                fall.display.setPos(p.getX(), p.getY() + 25 - fall.ticks * 2, p.getZ());
                fall.display.setDeltaMovement(0, 0, 0);
                fall.display.hasImpulse = true;
                continue;
            }
            FALLS.remove(id);
            impact(p, fall);
        }
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CompoundTag d = data(p);
            long end = d.getLong("acFuriaEnd");
            if (end > 0 && server.overworld().getGameTime() >= end) {
                superpower(p, "remove");
                d.remove("acFuriaEnd");
            }
            if (!d.getBoolean("acUnworthy")) continue;
            if (has(p, "powerborne:worthiness/worthy")) {
                redeem(p); // la recuperó por otro camino
                continue;
            }
            // Si no es digno, no puede cargar el Mjolnir
            ResourceLocation mjolnir = new ResourceLocation("powerborne", "mjolnir");
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack stack = p.getInventory().getItem(i);
                if (mjolnir.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                    p.drop(p.getInventory().removeItemNoUpdate(i), false);
                }
            }
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        FALLS.forEach((id, fall) -> {
            if (fall.display != null) fall.display.discard();
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(id);
            if (p != null && !fall.item.isEmpty() && !p.getInventory().add(fall.item)) p.drop(fall.item, false);
        });
        FALLS.clear();
    }
}
