package com.armacontrol;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.ForgeRegistries;

/** Thor se pone o se quita el traje con un rayo, usando la tecla "Switch Mode" de Powerborne. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class ThorSuit {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArmaControl.MODID, "suit"), () -> "1", "1"::equals, "1"::equals);

    public record Change() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> { CHANNEL.registerMessage(0, Change.class, (m, b) -> {}, b -> new Change(),
                (m, c) -> {
                    c.get().enqueueWork(() -> change(c.get().getSender()));
                    c.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER)); });
    }

    private static boolean isSuit(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals("powerborne:thor_suit");
    }

    private static final String SENTRY_OFF = "armacontrolSentryOff";

    static boolean isSentryOff(Player p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(SENTRY_OFF);
    }

    // Con los poderes apagados sigues siendo Sentry: no puedes usar otro vial
    @Mod.EventBusSubscriber(modid = ArmaControl.MODID)
    public static class NoVials {
        private static boolean block(Player p, ItemStack stack) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (p.level().isClientSide || id == null || !id.toString().equals("powerborne:filled_vial")
                    || !isSentryOff(p)) return false;
            p.displayClientMessage(Component.literal("Ya tienes los poderes de Sentry, aunque estén apagados"), true);
            return true;
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void air(PlayerInteractEvent.RightClickItem e) {
            if (block(e.getEntity(), e.getItemStack())) e.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onBlock(PlayerInteractEvent.RightClickBlock e) {
            if (block(e.getEntity(), e.getItemStack())) e.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onEntity(PlayerInteractEvent.EntityInteract e) {
            if (block(e.getEntity(), e.getItemStack())) e.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void drink(LivingEntityUseItemEvent.Start e) {
            if (e.getEntity() instanceof Player p && block(p, e.getItem())) e.setCanceled(true);
        }
    }

    // Como Bob: apaga sus poderes para que no salga The Void. Devuelve true si la tecla era para Sentry
    private static boolean toggleSentry(ServerPlayer p) {
        // Se guarda en PERSISTED_NBT_TAG para que morir con los poderes apagados no los borre
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String powers = ServerControl.readPowers(p);
        boolean off = saved.getBoolean(SENTRY_OFF);
        if (!off && !powers.contains("powerborne:sentry,") && !powers.contains("powerborne:sentry]")
                && !powers.contains("powerborne:void")) return false;
        if (p.getCooldowns().isOnCooldown(net.minecraft.world.item.Items.LIGHTNING_ROD)) return true;

        if (!off && (powers.contains("powerborne:void") || p.getTags().contains("powerborne.void_active"))) {
            p.displayClientMessage(Component.literal("The Void no te deja apagar tus poderes"), true);
            return true;
        }
        try {
            Class.forName("net.threetag.palladium.power.SuperpowerUtil")
                    .getMethod(off ? "addSuperpower" : "removeSuperpower", LivingEntity.class, ResourceLocation.class)
                    .invoke(null, p, new ResourceLocation("powerborne", "sentry"));
        } catch (ReflectiveOperationException ex) {
            p.sendSystemMessage(Component.literal("[armacontrol] " + ex));
            return true;
        }
        sentrySuit(p, saved, off);
        saved.putBoolean(SENTRY_OFF, !off);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
        p.getCooldowns().addCooldown(net.minecraft.world.item.Items.LIGHTNING_ROD, 40);
        p.displayClientMessage(Component.literal(off ? "Poderes de Sentry encendidos"
                : "Poderes de Sentry apagados"), true);
        p.serverLevel().playSound(null, p.blockPosition(),
                off ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
                SoundSource.PLAYERS, 1.0F, 1.2F);
        return true;
    }

    private static boolean isSentrySuit(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals("powerborne:sentry_suit");
    }

    // Encender pone el traje; apagar lo quita y lo guarda para la próxima vez
    private static void sentrySuit(ServerPlayer p, CompoundTag saved, boolean turningOn) {
        String key = "armacontrolSentrySuit";
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        if (!turningOn) {
            if (isSentrySuit(chest)) {
                saved.put(key, chest.save(new CompoundTag()));
                p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            }
            return;
        }
        if (isSentrySuit(chest)) return;

        ItemStack suit = ItemStack.of(saved.getCompound(key));
        saved.remove(key);
        Inventory inventory = p.getInventory();
        for (int i = 0; suit.isEmpty() && i < inventory.items.size(); i++) {
            if (isSentrySuit(inventory.items.get(i))) {
                suit = inventory.items.get(i);
                inventory.items.set(i, ItemStack.EMPTY);
            }
        }
        if (suit.isEmpty()) {
            ResourceLocation id = new ResourceLocation("powerborne", "sentry_suit");
            if (!ForgeRegistries.ITEMS.containsKey(id)) return;
            suit = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
            suit.getOrCreateTag().putBoolean("cosmetic", true);
        }
        // Lo que llevabas en la pechera pasa al inventario (o cae si está lleno)
        if (!chest.isEmpty()) {
            ItemStack before = chest.copy();
            if (!inventory.add(before)) p.drop(before, false);
        }
        p.setItemSlot(EquipmentSlot.CHEST, suit);
    }

    // Dos formas de comprobarlo: los datos que Palladium guarda en el jugador y su comando
    private static boolean isThor(ServerPlayer p) {
        String saved = p.saveWithoutId(new CompoundTag()).getCompound("ForgeCaps").toString();
        return saved.contains("powerborne:god_of_thunder")
                || ServerControl.readPowers(p).toLowerCase().contains("thunder");
    }

    // Pasa el escudo de la mano (principal o secundaria) al slot de espalda de Curios
    private static boolean stowShield(ServerPlayer p) {
        InteractionHand hand = isShield(p.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : isShield(p.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) return drawShield(p);

        boolean stored = top.theillusivec4.curios.api.CuriosApi.getCuriosHelper().getCuriosHandler(p)
                .resolve()
                .flatMap(curios -> curios.getStacksHandler("back"))
                .map(back -> {
                    var stacks = back.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        if (!stacks.getStackInSlot(i).isEmpty()) continue;
                        stacks.setStackInSlot(i, p.getItemInHand(hand).copy());
                        p.setItemInHand(hand, ItemStack.EMPTY);
                        return true;
                    }
                    return false;
                })
                .orElse(false);

        if (stored) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        } else {
            p.displayClientMessage(Component.literal("Ya llevas algo en la espalda"), true);
        }
        return true;
    }

    // Con la mano vacía, saca el escudo de la espalda
    private static boolean drawShield(ServerPlayer p) {
        if (!p.getMainHandItem().isEmpty()) return false;
        // Thor y Sentry usan la tecla para lo suyo: ellos sacan el escudo agachados
        if (!p.isShiftKeyDown() && (isThor(p) || ServerControl.readPowers(p).contains("sentry")
                || p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(SENTRY_OFF))) {
            return false;
        }

        boolean drawn = top.theillusivec4.curios.api.CuriosApi.getCuriosHelper().getCuriosHandler(p)
                .resolve()
                .flatMap(curios -> curios.getStacksHandler("back"))
                .map(back -> {
                    var stacks = back.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        if (!isShield(stacks.getStackInSlot(i))) continue;
                        p.setItemInHand(InteractionHand.MAIN_HAND, stacks.getStackInSlot(i).copy());
                        stacks.setStackInSlot(i, ItemStack.EMPTY);
                        return true;
                    }
                    return false;
                })
                .orElse(false);

        if (drawn) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON,
                    SoundSource.PLAYERS, 1.0F, 1.2F);
        }
        return drawn;
    }

    private static boolean isShield(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return !stack.isEmpty() && id != null && id.toString().equals(Config.SHIELD.get());
    }

    private static void change(ServerPlayer p) {
        if (p == null || !p.isAlive()) return;
        if (stowShield(p)) return; // con el escudo en la mano, la tecla lo guarda
        if (toggleSentry(p)) return; // Sentry usa la misma tecla
        boolean thor = isThor(p);
        if (p.getCooldowns().isOnCooldown(net.minecraft.world.item.Items.LIGHTNING_ROD)) return;

        Inventory inventory = p.getInventory();
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        // Solo quien tiene el poder de Thor. El aviso sale si tienes el traje puesto o guardado
        if (!thor) {
            if (isSuit(chest) || inventory.items.stream().anyMatch(ThorSuit::isSuit)) {
                p.displayClientMessage(Component.literal("Solo Thor puede invocar el traje"), true);
            }
            return;
        }
        // El traje no pasa por el inventario: desaparece y queda guardado en los datos del jugador
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String key = "armacontrolThorSuit";
        if (isSuit(chest)) {
            saved.put(key, chest.save(new CompoundTag()));
            p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        } else {
            ItemStack suit = ItemStack.of(saved.getCompound(key));
            saved.remove(key);
            // La primera vez se usa el que tengas en el inventario, o uno básico
            for (int i = 0; suit.isEmpty() && i < inventory.items.size(); i++) {
                if (isSuit(inventory.items.get(i))) {
                    suit = inventory.items.get(i);
                    inventory.items.set(i, ItemStack.EMPTY);
                }
            }
            if (suit.isEmpty()) {
                ResourceLocation id = new ResourceLocation("powerborne", "thor_suit");
                if (!ForgeRegistries.ITEMS.containsKey(id)) return;
                suit = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
                suit.getOrCreateTag().putBoolean("cosmetic", true);
            }
            if (!chest.isEmpty()) {
                ItemStack before = chest.copy();
                if (!inventory.add(before)) p.drop(before, false);
            }
            p.setItemSlot(EquipmentSlot.CHEST, suit);
        }
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);

        p.getCooldowns().addCooldown(net.minecraft.world.item.Items.LIGHTNING_ROD, 30);
        ServerLevel level = p.serverLevel();
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(p.position());
            bolt.setVisualOnly(true); // no quema ni hace daño
            level.addFreshEntity(bolt);
        }
        level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.0F);
    }
}
