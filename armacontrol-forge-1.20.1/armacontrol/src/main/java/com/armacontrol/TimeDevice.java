package com.armacontrol;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Aparato de viaje en el tiempo: lleva a una copia intacta del mundo (misma semilla) y trae de vuelta. */
public class TimeDevice extends Item {
    private static final ResourceLocation ID = new ResourceLocation(ArmaControl.MODID, "dispositivo_temporal");
    private static final ResourceKey<Level> PAST = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(ArmaControl.MODID, "pasado"));
    static final ResourceKey<Level> FUTURE = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(ArmaControl.MODID, "futuro"));
    private static final String RETURN = "armacontrolPresente", CHOICE = "armacontrolFuturo";

    public TimeDevice() {
        super(new Item.Properties().stacksTo(1));
    }

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Register {
        @SubscribeEvent
        public static void items(RegisterEvent e) {
            e.register(ForgeRegistries.Keys.ITEMS, helper -> helper.register(ID, new TimeDevice()));
        }

        @SubscribeEvent
        public static void tabs(BuildCreativeModeTabContentsEvent e) {
            if (e.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            Item item = ForgeRegistries.ITEMS.getValue(ID);
            if (item != null) e.accept(new ItemStack(item));
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) choose(p);
            else travel(p);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    // Agachado: cambia entre pasado y futuro
    private void choose(ServerPlayer p) {
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        boolean future = !saved.getBoolean(CHOICE);
        saved.putBoolean(CHOICE, future);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
        p.displayClientMessage(Component.literal(future ? "Destino: el futuro" : "Destino: el pasado (día 0)"), true);
    }

    private void travel(ServerPlayer p) {
        p.getCooldowns().addCooldown(this, 100);
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        ResourceKey<Level> here = p.level().dimension();

        if (here == PAST || here == FUTURE) { // volver al presente, al mismo sitio desde el que saliste
            ServerLevel present = p.server.overworld();
            CompoundTag back = saved.getCompound(RETURN);
            if (back.isEmpty()) {
                jump(p, present, present.getSharedSpawnPos().getX() + 0.5,
                        present.getSharedSpawnPos().getY(), present.getSharedSpawnPos().getZ() + 0.5);
            } else {
                jump(p, present, back.getDouble("x"), back.getDouble("y"), back.getDouble("z"));
            }
            p.displayClientMessage(Component.literal("De vuelta al presente"), true);
            return;
        }

        if (here != Level.OVERWORLD) {
            p.displayClientMessage(Component.literal("Solo funciona desde el mundo normal"), true);
            return;
        }
        boolean future = saved.getBoolean(CHOICE);
        ServerLevel past = p.server.getLevel(future ? FUTURE : PAST);
        if (past == null) {
            p.displayClientMessage(Component.literal("No disponible: cierra y vuelve a abrir el mundo"), true);
            return;
        }
        CompoundTag back = new CompoundTag();
        back.putDouble("x", p.getX());
        back.putDouble("y", p.getY());
        back.putDouble("z", p.getZ());
        saved.put(RETURN, back);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);

        int x = p.getBlockX(), z = p.getBlockZ();
        past.getChunk(x >> 4, z >> 4); // genera la zona antes de mirar la altura
        int y = past.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        jump(p, past, x + 0.5, y, z + 0.5);
        // Caída suave por si el suelo cambia al llegar al futuro
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0));
        p.displayClientMessage(Component.literal(future ? "Has viajado al futuro" : "Has viajado al inicio de tu mundo"), true);
    }

    private static void jump(ServerPlayer p, ServerLevel to, double x, double y, double z) {
        flash(p.serverLevel(), p);
        p.stopRiding();
        p.teleportTo(to, x, y, z, p.getYRot(), p.getXRot());
        p.fallDistance = 0;
        flash(to, p);
    }

    private static void flash(ServerLevel level, ServerPlayer p) {
        level.sendParticles(ParticleTypes.FLASH, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY() + 1, p.getZ(), 80, 0.4, 0.8, 0.4, 0.2);
        level.playSound(null, p.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.6F);
    }
}
