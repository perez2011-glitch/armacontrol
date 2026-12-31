package com.armacontrol;

import java.util.ArrayList;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraft.resources.ResourceLocation;

/** Sentry y The Void rompen el Mjolnir o la Stormbreaker: 3 golpes agachado. Las grietas se quedan. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class BreakWeapon {
    private static final ResourceLocation HAMMER_SHARD =
            new ResourceLocation(ArmaControl.MODID, "fragmento_mjolnir");
    private static final ResourceLocation AXE_SHARD =
            new ResourceLocation(ArmaControl.MODID, "fragmento_stormbreaker");

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Shards {
        // Los fragmentos salen en creativo, por si se pierden
        @SubscribeEvent
        public static void tabs(BuildCreativeModeTabContentsEvent e) {
            if (e.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            for (ResourceLocation id : new ResourceLocation[] {HAMMER_SHARD, AXE_SHARD}) {
                Item shard = ForgeRegistries.ITEMS.getValue(id);
                if (shard != null) e.accept(new ItemStack(shard));
            }
        }

        @SubscribeEvent
        public static void register(RegisterEvent e) {
            e.register(ForgeRegistries.Keys.ITEMS, helper -> {
                helper.register(HAMMER_SHARD, new Item(new Item.Properties().fireResistant()));
                helper.register(AXE_SHARD, new Item(new Item.Properties().fireResistant()));
            });
        }
    }

    // Arma lanzada contra un Sentry o The Void agachado: se hace pedazos al golpearlo
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void thrown(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        Entity weapon = e.getSource().getDirectEntity();
        if (weapon == null) return;
        boolean mjolnir = weapon.getTags().contains("powerborne.mjolnir_projectile");
        if (!mjolnir && !weapon.getTags().contains("powerborne.stormbreaker_projectile")) return;
        if (weapon.isRemoved()) { // ya se rompió en este mismo golpe
            e.setCanceled(true);
            return;
        }
        if (!(weapon instanceof TraceableEntity t) || !(t.getOwner() instanceof ServerPlayer owner)
                || owner == p || !canBreak(p)) return;
        try {
            // Se borra la copia que Powerborne le devolvería al lanzador
            CompoundTag data = (CompoundTag) owner.getClass().getMethod("kjs$getPersistentData").invoke(owner);
            data.remove(mjolnir ? "MjolnirThrownItem" : "StormbreakerThrownItem");
        } catch (ReflectiveOperationException ex) {
            return;
        }
        e.setCanceled(true);
        shatter(p.serverLevel(), weapon, mjolnir ? HAMMER_SHARD : AXE_SHARD);
        p.displayClientMessage(Component.literal("Has hecho pedazos el arma"), true);
    }

    private static boolean canBreak(ServerPlayer p) {
        String powers = ServerControl.readPowers(p);
        return powers.contains("sentry,") || powers.contains("sentry]") || powers.contains("void");
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        Entity clicked = e.getTarget();
        Entity root = clicked.getVehicle() != null ? clicked.getVehicle() : clicked;
        if (!(root instanceof ArmorStand stand) || stand.getTags().contains("powerborne.fresh")) return;
        boolean mjolnir = stand.getTags().contains("powerborne.mjolnir");
        if (!mjolnir && !stand.getTags().contains("powerborne.stormbreaker")) return;

        if (!canBreak(p)) return;
        e.setCanceled(true);
        ItemStack weapon = stand.getMainHandItem();
        if (weapon.isEmpty() || p.getCooldowns().isOnCooldown(weapon.getItem())) return;
        p.getCooldowns().addCooldown(weapon.getItem(), 12);

        ServerLevel level = p.serverLevel();
        // Las grietas se guardan en el propio objeto, así que siguen ahí si lo recogen
        int cracks = weapon.getOrCreateTag().getInt("acCracks") + 1;
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, weapon.copy()),
                stand.getX(), stand.getY() + 0.6, stand.getZ(), cracks * 14, 0.2, 0.2, 0.2, 0.18);
        if (cracks < 3) {
            weapon.getOrCreateTag().putInt("acCracks", cracks);
            weapon.getOrCreateTag().putBoolean("acCracked", true);
            if (cracks == 2) weapon.getOrCreateTag().putBoolean("acBadly", true);
            level.playSound(null, stand.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
                    0.8F, 0.6F + cracks * 0.3F);
            p.displayClientMessage(Component.literal("El arma se agrieta: " + cracks + "/3"), true);
            return;
        }
        shatter(level, stand, mjolnir ? HAMMER_SHARD : AXE_SHARD);
        p.displayClientMessage(Component.literal("Has hecho pedazos el arma"), true);
    }

    // Como en Ragnarok: estalla en pedazos con una onda de energía
    private static void shatter(ServerLevel level, Entity stand, ResourceLocation shardId) {
        double x = stand.getX(), y = stand.getY() + 0.7, z = stand.getZ();
        for (Entity rider : new ArrayList<>(stand.getPassengers())) rider.discard();
        stand.discard();

        Item shard = ForgeRegistries.ITEMS.getValue(shardId);
        for (int i = 0; i < 8 && shard != null; i++) {
            double angle = i * Math.PI / 4;
            ItemEntity piece = new ItemEntity(level, x, y, z, new ItemStack(shard),
                    Math.cos(angle) * 0.35, 0.35 + level.random.nextDouble() * 0.25, Math.sin(angle) * 0.35);
            piece.setPickUpDelay(40);
            piece.setUnlimitedLifetime();
            piece.setGlowingTag(true); // para encontrar todos los pedazos
            level.addFreshEntity(piece);
        }

        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(x, stand.getY(), z);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        level.sendParticles(ParticleTypes.FLASH, x, y, z, 3, 0.2, 0.2, 0.2, 0);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 150, 0.4, 0.4, 0.4, 1.2);
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 6, 0.6, 0.4, 0.6, 0);
        level.playSound(null, stand.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 2.0F, 0.5F);
        level.playSound(null, stand.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.5F, 0.8F);
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, stand.getBoundingBox().inflate(6))) {
            Vec3 away = other.position().subtract(x, stand.getY(), z).normalize();
            other.setDeltaMovement(away.x * 1.4, 0.6, away.z * 1.4);
            other.hurtMarked = true;
        }
    }
}
