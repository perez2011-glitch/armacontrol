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
import java.util.Optional;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

/** Aparato de viaje en el tiempo: lleva a una copia intacta del mundo (misma semilla) y trae de vuelta. */
public class TimeDevice extends Item {
    private static final ResourceLocation ID = new ResourceLocation(ArmaControl.MODID, "dispositivo_temporal");
    private static final ResourceKey<Level> PAST = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(ArmaControl.MODID, "pasado"));
    static final ResourceKey<Level> FUTURE = ResourceKey.create(Registries.DIMENSION,
            new ResourceLocation(ArmaControl.MODID, "futuro"));
    private static final String RETURN = "armacontrolPresente";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArmaControl.MODID, "tiempo"), () -> "1", "1"::equals, "1"::equals);

    /** destino: 0 = presente, 1 = pasado, 2 = futuro. */
    public record Travel(int destination) {}

    public TimeDevice() {
        super(new Item.Properties().stacksTo(1));
    }

    @Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Register {
        @SubscribeEvent
        public static void setup(FMLCommonSetupEvent e) {
            e.enqueueWork(() -> {
                CHANNEL.registerMessage(0, Travel.class, (m, b) -> b.writeVarInt(m.destination),
                        b -> new Travel(b.readVarInt()), (m, c) -> {
                            c.get().enqueueWork(() -> request(c.get().getSender(), m.destination));
                            c.get().setPacketHandled(true);
                        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            });
        }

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
        if (level.isClientSide) { // abre el menú de la tablet
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.armacontrol.client.TimeScreen.open());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void request(ServerPlayer p, int destination) {
        if (p == null || !p.isAlive() || destination < 0 || destination > 2) return;
        // Hay que tener la tablet en la mano y esperar la recarga
        ItemStack stack = p.getMainHandItem().getItem() instanceof TimeDevice ? p.getMainHandItem() : p.getOffhandItem();
        if (!(stack.getItem() instanceof TimeDevice device) || p.getCooldowns().isOnCooldown(device)) return;

        ResourceKey<Level> here = p.level().dimension();
        boolean away = here == PAST || here == FUTURE;
        if (!away && here != Level.OVERWORLD) {
            p.displayClientMessage(Component.literal("Solo funciona desde el mundo normal"), true);
            return;
        }
        ResourceKey<Level> target = destination == 1 ? PAST : destination == 2 ? FUTURE : Level.OVERWORLD;
        if (target == here) {
            p.displayClientMessage(Component.literal("Ya estás ahí"), true);
            return;
        }
        ServerLevel to = p.server.getLevel(target);
        if (to == null) {
            p.displayClientMessage(Component.literal("No disponible: cierra y vuelve a abrir el mundo"), true);
            return;
        }
        p.getCooldowns().addCooldown(device, 100);
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);

        if (destination == 0) { // al mismo sitio desde el que saliste
            CompoundTag back = saved.getCompound(RETURN);
            if (back.isEmpty()) {
                jump(p, to, to.getSharedSpawnPos().getX() + 0.5, to.getSharedSpawnPos().getY(),
                        to.getSharedSpawnPos().getZ() + 0.5);
            } else {
                jump(p, to, back.getDouble("x"), back.getDouble("y"), back.getDouble("z"));
            }
            p.displayClientMessage(Component.literal("De vuelta al presente"), true);
            return;
        }

        if (!away) { // recuerda dónde estabas en el presente
            CompoundTag back = new CompoundTag();
            back.putDouble("x", p.getX());
            back.putDouble("y", p.getY());
            back.putDouble("z", p.getZ());
            saved.put(RETURN, back);
            p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
        }
        int x = p.getBlockX(), z = p.getBlockZ();
        to.getChunk(x >> 4, z >> 4); // genera la zona antes de mirar la altura
        int y = to.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        jump(p, to, x + 0.5, y, z + 0.5);
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0));
        p.displayClientMessage(Component.literal(destination == 2
                ? "Has viajado al futuro" : "Has viajado al inicio de tu mundo"), true);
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
