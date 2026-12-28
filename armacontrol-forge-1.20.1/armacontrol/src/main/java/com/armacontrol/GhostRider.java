package com.armacontrol;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Une el addon de FSang18 (instalado aparte) con este mod. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class GhostRider {
    private static final String POWER = "fsang_secondary:spirit_of_vengeance";
    private static final String COUNT = "armacontrolNether";
    private static final String RIDING = "armacontrol.hellbike", WAS_FORM = "armacontrol.wasform",
            SHIFT_UP = "armacontrol.shiftup";
    private static final String FORM = "FSang.SoV.Form", BIKE = "FSang.SoV.Bike";
    private static final String UNLOCKED = "armacontrol.unlocked";
    private static final String SUITED = "armacontrol.suited", MARK = "armacontrolSuit", OLD = "armacontrolArmor";
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.CHEST};
    private static final String[] PIECES = {"chestplate"};

    // Pone el traje del addon y guarda lo que llevabas
    private static void suitUp(ServerPlayer p) {
        CompoundTag old = new CompoundTag();
        for (int i = 0; i < SLOTS.length; i++) {
            ResourceLocation id = new ResourceLocation("fsang", "ghost_rider_robbie_" + PIECES[i]);
            if (!ForgeRegistries.ITEMS.containsKey(id)) return;
            ItemStack piece = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
            piece.getOrCreateTag().putBoolean(MARK, true);
            old.put(SLOTS[i].getName(), p.getItemBySlot(SLOTS[i]).save(new CompoundTag()));
            p.setItemSlot(SLOTS[i], piece);
        }
        var root = p.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(OLD, old);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        p.addTag(SUITED);
    }

    // Quita el traje y devuelve tu armadura
    private static void suitDown(ServerPlayer p) {
        if (!p.getTags().contains(SUITED)) return;
        var saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag old = saved.getCompound(OLD);
        for (EquipmentSlot slot : SLOTS) {
            ItemStack before = ItemStack.of(old.getCompound(slot.getName()));
            ItemStack now = p.getItemBySlot(slot);
            if (now.hasTag() && now.getTag().getBoolean(MARK)) p.setItemSlot(slot, before);
            else if (!before.isEmpty() && !p.getInventory().add(before)) p.drop(before, false);
        }
        // Borra piezas del traje que se hayan movido al inventario
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack stack = p.getInventory().getItem(i);
            if (stack.hasTag() && stack.getTag().getBoolean(MARK)) {
                p.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        saved.remove(OLD);
        p.removeTag(SUITED);
    }
    private static final ResourceLocation CHOPPER = new ResourceLocation("armacontrol", "chopper");

    private static boolean hasPower(ServerPlayer p) {
        return ServerControl.readPowers(p).toLowerCase().contains("vengeance");
    }

    private static int command(ServerPlayer p, String text) {
        return p.server.getCommands().performPrefixedCommand(
                p.createCommandSourceStack().withPermission(2).withSuppressedOutput(), text);
    }

    // Como en Powerborne: con el poder se tienen todas las habilidades, sin tokens
    private static void unlockAll(ServerPlayer p) {
        List<String> abilities = buyable(p);
        int done = 0;
        for (String ability : abilities) {
            String args = " @s " + POWER + " " + ability;
            if (command(p, "palladium ability unlock" + args) > 0 || command(p, "ability unlock" + args) > 0) done++;
        }
        if (done == 0) {
            p.sendSystemMessage(Component.literal("[armacontrol] No se pudieron desbloquear las habilidades ("
                    + abilities.size() + " encontradas)."));
        }
        p.addTag(UNLOCKED);
    }

    // Lee del addon qué habilidades son de compra
    private static List<String> buyable(ServerPlayer p) {
        List<String> names = new ArrayList<>();
        ResourceLocation file = new ResourceLocation("fsang_secondary", "palladium/powers/spirit_of_vengeance.json");
        var resource = p.server.getResourceManager().getResource(file);
        if (resource.isEmpty()) return names;
        try (BufferedReader reader = resource.get().openAsReader()) {
            reader.mark(1);
            if (reader.read() != 0xFEFF) reader.reset();
            JsonObject abilities = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("abilities");
            for (Map.Entry<String, com.google.gson.JsonElement> entry : abilities.entrySet()) {
                if (entry.getValue().toString().contains("_buyable")) names.add(entry.getKey());
            }
        } catch (Exception ex) {
            p.sendSystemMessage(Component.literal("[armacontrol] " + ex));
        }
        return names;
    }

    // 5 aldeanos en el Nether dan el poder
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer dead) {
            if (dead.getTags().contains(RIDING)) end(dead);
            suitDown(dead); // para que caiga tu armadura y no el traje
            return;
        }
        if (!(e.getEntity() instanceof Villager) || e.getEntity().level().dimension() != Level.NETHER
                || !(e.getSource().getEntity() instanceof ServerPlayer p) || hasPower(p)) return;

        var root = p.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        int kills = saved.getInt(COUNT) + 1;
        if (kills < 5) {
            p.displayClientMessage(Component.literal("Almas: " + kills + "/5"), true);
        } else if (command(p, "palladium superpower add " + POWER + " @s") > 0
                || command(p, "superpower add " + POWER + " @s") > 0) {
            kills = 0;
            p.sendSystemMessage(Component.literal("El Espíritu de la Venganza te ha elegido."));
        } else {
            p.sendSystemMessage(Component.literal("No se pudo dar el poder. ¿Está instalado el addon de FSang?"));
        }
        saved.putInt(COUNT, kills);
        root.put(Player.PERSISTED_NBT_TAG, saved);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || !p.isAlive()) return;

        // El traje sigue a la transformación
        if (p.tickCount % 5 == 0) {
            if (!p.getTags().contains(FORM)) suitDown(p);
            else if (!p.getTags().contains(SUITED)) suitUp(p);
        }

        if (p.tickCount % 200 == 100) {
            boolean has = hasPower(p);
            if (!has) p.removeTag(UNLOCKED);
            else if (!p.getTags().contains(UNLOCKED)) unlockAll(p);
        }

        if (p.getTags().contains(RIDING)) {
            // Se baja al agacharse de nuevo, o si el addon quita la moto
            if (!p.isShiftKeyDown()) p.addTag(SHIFT_UP);
            else if (p.getTags().contains(SHIFT_UP)) end(p);
            if (p.getTags().contains(RIDING) && !p.getTags().contains(BIKE)) end(p);
            return;
        }

        Entity vehicle = p.getVehicle();
        if (vehicle == null || !CHOPPER.equals(ForgeRegistries.ENTITY_TYPES.getKey(vehicle.getType()))
                || p.tickCount % 10 != 0 || !hasPower(p)) return;
        p.stopRiding();
        vehicle.discard();
        if (p.getTags().contains(FORM)) p.addTag(WAS_FORM);
        p.addTag(FORM);
        p.addTag(BIKE);
        p.addTag(RIDING);
        p.removeTag(SHIFT_UP);
    }

    // Vuelve a aparecer la chopper
    private static void end(ServerPlayer p) {
        p.removeTag(RIDING);
        p.removeTag(SHIFT_UP);
        p.removeTag(BIKE);
        if (!p.getTags().contains(WAS_FORM)) p.removeTag(FORM);
        p.removeTag(WAS_FORM);

        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(CHOPPER);
        if (type == null) return;
        Entity bike = type.spawn(p.serverLevel(), p.blockPosition(), MobSpawnType.EVENT);
        if (bike != null) bike.setYRot(p.getYRot());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getTags().contains(RIDING)) end(p);
    }
}
