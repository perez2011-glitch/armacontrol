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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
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

    // Dos formas de comprobarlo: los datos que Palladium guarda en el jugador y su comando
    private static boolean isThor(ServerPlayer p) {
        String saved = p.saveWithoutId(new CompoundTag()).getCompound("ForgeCaps").toString();
        return saved.contains("powerborne:god_of_thunder")
                || ServerControl.readPowers(p).toLowerCase().contains("thunder");
    }

    private static void change(ServerPlayer p) {
        if (p == null || !p.isAlive()) return;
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
        if (isSuit(chest)) {
            // Quitarse el traje
            if (inventory.getFreeSlot() < 0) {
                p.displayClientMessage(Component.literal("No tienes espacio para guardar el traje"), true);
                return;
            }
            p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            inventory.add(chest.copy());
        } else {
            int slot = -1;
            for (int i = 0; i < inventory.items.size(); i++) {
                if (isSuit(inventory.items.get(i))) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return; // sin mensaje: otros héroes usan la misma tecla
            ItemStack suit = inventory.items.get(slot);
            inventory.items.set(slot, chest.copy()); // tu pechera queda donde estaba el traje
            p.setItemSlot(EquipmentSlot.CHEST, suit);
        }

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
