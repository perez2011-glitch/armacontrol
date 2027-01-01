package com.armacontrol;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class ServerControl {
    private static class Session {
        Entity weapon; Vec3 pos, vel; float yaw, pitch; int ticks;
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final List<Entity> PENDING = new ArrayList<>();
    private static final Set<Entity> SHIELDS = new HashSet<>(); // escudos en el aire
    private static final Set<Entity> FLYING = new HashSet<>(); // martillos lanzados
    static final Set<ArmorStand> STANDS = new HashSet<>(); // armas dejadas en el mundo

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        Entity en = e.getEntity();
        // Las etiquetas pueden leerse aquí; se filtran al publicar
        if (en instanceof ArmorStand stand) STANDS.add(stand);
        if (e.loadedFromDisk()) return;
        if (en instanceof LivingEntity || en instanceof ItemEntity) return;
        PENDING.add(en);
    }

    // Powerborne lanza "palladium:custom_projectile" y distingue las armas con etiquetas
    private static boolean isWeapon(Entity w, ResourceLocation id) {
        if (Config.ENTITIES.get().contains(id.toString())) return true;
        if (w.getTags().contains("powerborne.mjolnir_jump")) return false; // modo salto: vas montado
        boolean tagged = w.getTags().contains("powerborne.mjolnir_projectile")
                || w.getTags().contains("powerborne.stormbreaker_projectile");
        return tagged && returnTicks(w) == 0; // no tomar un arma que ya viene de vuelta
    }

    private static int returnTicks(Entity w) {
        return w.saveWithoutId(new CompoundTag()).getCompound("KubeJSPersistentData").getInt("ReturnTicks");
    }

    // Golpear entidades o bloques ya no hace volver el arma (el rayo se conserva)
    private static void disableReturnOnHit(Entity w) {
        boolean lightning = w.getTags().contains("powerborne.mjolnir_lightning")
                || w.getTags().contains("powerborne.stormbreaker_lightning");
        command(w, "data merge entity @s {CommandOnEntityHit:\""
                + (lightning ? "summon lightning_bolt ~ ~ ~" : "") + "\",CommandOnBlockHit:\"\"}");
    }

    private static void command(Entity w, String text) {
        if (w.getServer() == null) return;
        w.getServer().getCommands().performPrefixedCommand(
                w.createCommandSourceStack().withPermission(2).withSuppressedOutput(), text);
    }

    // Mismo comando que usa Powerborne: 0 = en vuelo, 1 = regresa a la mano
    private static void setReturnTicks(Entity w, int value) {
        command(w, "data merge entity @s {KubeJSPersistentData:{ReturnTicks:" + value + "}}");
    }

    // Rompe 3x3 sobre la cara golpeada
    private static void breakArea(ServerPlayer p, BlockHitResult hit) {
        ServerLevel level = p.serverLevel();
        Direction.Axis axis = hit.getDirection().getAxis();
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos pos = switch (axis) {
                    case X -> hit.getBlockPos().offset(0, a, b);
                    case Y -> hit.getBlockPos().offset(a, 0, b);
                    case Z -> hit.getBlockPos().offset(a, b, 0);
                };
                BlockState state = level.getBlockState(pos);
                // No rompe aire, líquidos, bedrock, cofres ni zonas protegidas
                if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || state.hasBlockEntity()
                        || state.getCollisionShape(level, pos).isEmpty()
                        || !level.mayInteract(p, pos)
                        || p.blockActionRestricted(level, pos, p.gameMode.getGameModeForPlayer())) continue;
                if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, p))) continue;
                level.destroyBlock(pos, false, p);
            }
        }
    }

    private static void tryStart(Entity w) {
        if (w.isRemoved() || !(w.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = null;
        if (w instanceof TraceableEntity t && t.getOwner() instanceof ServerPlayer p) owner = p;
        if (owner == null && level.getNearestPlayer(w, 6) instanceof ServerPlayer p) owner = p;
        if (owner == null || !owner.isShiftKeyDown() || owner.distanceToSqr(w) > 64) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(w.getType());
        if (id == null) return;
        if (Config.DEBUG.get()) owner.sendSystemMessage(Component.literal("[armacontrol] entidad: " + id));
        if (!isWeapon(w, id) || SESSIONS.containsKey(owner.getUUID())) return;

        Session s = new Session();
        s.weapon = w;
        s.pos = w.position();
        s.yaw = owner.getYRot();
        s.pitch = owner.getXRot();
        s.vel = Vec3.directionFromRotation(s.pitch, s.yaw).scale(Config.SPEED.get());
        SESSIONS.put(owner.getUUID(), s);
        if (!w.getTags().isEmpty()) disableReturnOnHit(w);
        ServerPlayer target = owner;
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), new Network.Start(w.getId()));
    }

    public static void steer(ServerPlayer p, Network.Steer m) {
        if (p == null) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        if (m.stop()) { end(p); return; }
        if (Float.isFinite(m.yaw()) && Float.isFinite(m.pitch())) {
            s.yaw = m.yaw();
            s.pitch = Math.max(-90, Math.min(90, m.pitch()));
        }
    }

    private static void end(ServerPlayer p) {
        Session s = SESSIONS.remove(p.getUUID());
        if (s == null) return;
        if (!s.weapon.isRemoved()) {
            s.weapon.setDeltaMovement(s.vel.scale(0.4));
            s.weapon.hurtMarked = true;
            if (!s.weapon.getTags().isEmpty()) setReturnTicks(s.weapon, 1);
        }
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Network.Stop());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        List<Entity> news = new ArrayList<>(PENDING);
        PENDING.clear();
        news.forEach(ServerControl::tryStart);
        for (Entity n : news) {
            if (n.getTags().contains("powerborne.vibranium_shield_projectile")
                    && !n.getTags().contains("powerborne.spinning_shield")) SHIELDS.add(n);
        }
        tickShields();
        for (Entity n : news) {
            if (n.getTags().contains("powerborne.mjolnir_projectile")) FLYING.add(n);
        }
        FLYING.removeIf(Entity::isRemoved);
        if (e.getServer().getTickCount() % 5 == 0) hideDoubleCall(e.getServer());
        if (e.getServer().getTickCount() % 40 == 0) {
            e.getServer().getPlayerList().getPlayers().forEach(ServerControl::updateCallPower);
        }
        if (e.getServer().getTickCount() % 20 == 0) publishStands(e.getServer());

        for (UUID uuid : new ArrayList<>(SESSIONS.keySet())) {
            Session s = SESSIONS.get(uuid);
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(uuid);
            if (p == null) { SESSIONS.remove(uuid); continue; }
            Entity w = s.weapon;
            boolean storm = w.getTags().contains("powerborne.stormbreaker_projectile");
            int seconds = storm ? Config.SECONDS_STORM.get() : Config.SECONDS.get();
            s.ticks++;
            if (w.isRemoved() || !p.isAlive() || w.level() != p.level()
                    || (seconds > 0 && s.ticks > seconds * 20L)) { end(p); continue; }

            double speed = Config.SPEED.get(), t = Config.TURN.get();
            Vec3 want = Vec3.directionFromRotation(s.pitch, s.yaw);
            Vec3 dir = s.vel.normalize().scale(1 - t).add(want.scale(t));
            if (dir.lengthSqr() < 1.0E-4) dir = want;
            s.vel = dir.normalize().scale(speed);
            Vec3 next = s.pos.add(s.vel);

            double range = storm ? Config.RANGE_STORM.get() : Config.RANGE.get();
            // Más allá de esto el juego deja de enviar el arma a tu cliente y la cámara falla
            double gameLimit = Math.min(Math.min(e.getServer().getPlayerList().getViewDistance(),
                    e.getServer().getPlayerList().getSimulationDistance()),
                    w.getType().clientTrackingRange()) * 16 - 4;
            double distance = next.distanceTo(p.position());
            if (range > 0 && distance > range) { end(p); continue; }
            if (distance > gameLimit) {
                p.displayClientMessage(Component.literal(
                        "Límite del juego: " + (int) gameLimit + " bloques"), true);
                end(p);
                continue;
            }

            BlockHitResult hit = w.level().clip(new ClipContext(s.pos, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, w));
            // Pasados 3 segundos, rompe lo que choca y sigue volando
            for (int i = 0; i < 3 && s.ticks >= Config.BREAK_SECONDS.get() * 20 && hit.getType() != HitResult.Type.MISS; i++) {
                breakArea(p, hit);
                hit = w.level().clip(new ClipContext(s.pos, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, w));
            }
            // Antes de los 3 segundos, o si el bloque no se puede romper, se suelta el control
            if (hit.getType() != HitResult.Type.MISS) { end(p); continue; }

            // Si golpeó algo, Powerborne intenta devolverla: se mantiene en vuelo
            if (returnTicks(w) > 0) setReturnTicks(w, 0);

            s.pos = next;
            w.setPos(next.x, next.y, next.z);
            w.setDeltaMovement(s.vel);
            w.hasImpulse = true;
            Network.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> w),
                    new Network.Pos(w.getId(), next.x, next.y, next.z));
        }
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent e) {
        // El rayo de tu propio golpe no corta el control
        if (e.getEntity() instanceof ServerPlayer p && !e.getSource().is(DamageTypeTags.IS_LIGHTNING)) end(p);
    }

    // Compartir armas: quien la recoge pasa a ser el dueño (antes de que Powerborne lo revise)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void share(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Entity target = e.getTarget();
        boolean mjolnir = target.getTags().contains("powerborne.mjolnir");
        if (!mjolnir && !target.getTags().contains("powerborne.stormbreaker")) return;
        if (mjolnir && !isWorthy(p)) return; // el Mjolnir sigue exigiendo ser digno
        // El del cráter no recibe dueño: así Thor no puede llamarlo antes de levantarlo
        if (target.getTags().contains("powerborne.fresh")) {
            liftCrater(e, p, target);
            return;
        }
        String text = "data merge entity @s {KubeJSPersistentData:{OwnerUUID:\"" + p.getStringUUID() + "\"}}";
        command(target, text);
        if (target.getVehicle() != null) command(target.getVehicle(), text);
    }

    // Digno y con poderes: levanta el del cráter sin convertirse en Thor.
    // Sin poderes no se hace nada aquí y Powerborne le da los poderes de Thor.
    private static void liftCrater(PlayerInteractEvent.EntityInteract e, ServerPlayer p, Entity target) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !p.getMainHandItem().isEmpty()
                || !readPowers(p).contains("powerborne:")) return;
        ArmorStand stand = p.serverLevel().getEntitiesOfClass(ArmorStand.class,
                target.getBoundingBox().inflate(1.0),
                a -> a.getTags().contains("powerborne.fresh") && a.getTags().contains("powerborne.mjolnir"))
                .stream().findFirst().orElse(null);
        if (stand == null) return;

        ItemStack item = stand.getMainHandItem().copy();
        if (item.isEmpty()) {
            ResourceLocation id = new ResourceLocation("powerborne", "mjolnir");
            if (!ForgeRegistries.ITEMS.containsKey(id)) return;
            item = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
            item.getOrCreateTag().putBoolean("Unbreakable", true);
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, item);
        stand.discard();
        target.discard();
        STANDS.remove(stand);
        e.setCanceled(true);

        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(p.serverLevel());
        if (bolt != null) {
            bolt.moveTo(p.position());
            bolt.setVisualOnly(true);
            p.serverLevel().addFreshEntity(bolt);
        }
    }

    // Quita un martillo del cráter de las listas de "Call Weapon" (por si ya estaba anotado)
    private static void forget(MinecraftServer server, ArmorStand st) {
        if (!st.saveWithoutId(new CompoundTag()).getCompound("KubeJSPersistentData")
                .getString("OwnerUUID").isEmpty()) {
            command(st, "data merge entity @s {KubeJSPersistentData:{OwnerUUID:\"\"}}");
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
                data.getCompound("MjolnirStandLocs").remove(st.getStringUUID());
            } catch (ReflectiveOperationException ex) {
                return;
            }
        }
    }

    private static boolean isWorthy(ServerPlayer p) {
        Advancement a = p.server.getAdvancements()
                .getAdvancement(new ResourceLocation("powerborne", "worthiness/worthy"));
        return a != null && p.getAdvancements().getOrStartProgress(a).isDone();
    }

    // Anota cada arma dejada en la lista de "Call Weapon" de todos los jugadores
    private static void publishStands(MinecraftServer server) {
        STANDS.removeIf(st -> st.isRemoved()
                || !(st.getTags().contains("powerborne.mjolnir") || st.getTags().contains("powerborne.stormbreaker")));
        for (ArmorStand st : STANDS) {
            if (st.getTags().contains("powerborne.fresh")) { // el del cráter hay que levantarlo
                forget(server, st);
                continue;
            }
            if (st.getTags().contains("armacontrol.held")) continue; // agarrado con telequinesis: no se puede llamar
            ItemStack item = st.getMainHandItem();
            if (item.isEmpty()) continue;
            boolean mjolnir = st.getTags().contains("powerborne.mjolnir");

            CompoundTag entry = new CompoundTag();
            entry.putDouble("x", st.getX());
            entry.putDouble("y", st.getY());
            entry.putDouble("z", st.getZ());
            entry.putString("dim", st.level().dimension().location().toString());
            entry.putString("itemId", String.valueOf(ForgeRegistries.ITEMS.getKey(item.getItem())));
            if (item.getTag() != null) entry.putString("tagSnbt", item.getTag().toString());

            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (mjolnir && (!isWorthy(p) || hasThrown(p))) continue;
                try {
                    // Datos persistentes que KubeJS guarda en el jugador
                    CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
                    CompoundTag list = data.getCompound("MjolnirStandLocs");
                    list.put(st.getStringUUID(), entry.copy());
                    data.put("MjolnirStandLocs", list);
                } catch (ReflectiveOperationException ex) {
                    if (Config.DEBUG.get()) p.sendSystemMessage(Component.literal("[armacontrol] " + ex));
                }
            }
        }
    }

    // El proyectil de Palladium solo se envía a 4 chunks (60 bloques): se amplía a 32
    @SubscribeEvent
    public static void widenTracking(ServerAboutToStartEvent e) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(
                new ResourceLocation("palladium", "custom_projectile"));
        if (type == null || type.clientTrackingRange() >= 32) return;
        ToIntFunction<EntityType<?>> wide = t -> 32;
        // Se prueba cada campo y solo se queda el que de verdad cambia el alcance
        for (Field field : EntityType.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            boolean number = field.getType() == int.class;
            if (!number && field.getType() != ToIntFunction.class) continue;
            try {
                field.setAccessible(true);
                Object old = field.get(type);
                field.set(type, number ? (Object) 32 : wide);
                int result;
                try {
                    result = type.clientTrackingRange();
                } catch (RuntimeException ex) {
                    result = -1;
                }
                if (result == 32) return;
                field.set(type, old);
            } catch (ReflectiveOperationException ex) {
                return;
            }
        }
    }

    // Los dignos que no son Thor reciben una página de habilidades solo para llamar al Mjolnir
    private static void updateCallPower(ServerPlayer p) {
        String powers = readPowers(p);
        boolean has = powers.contains("llamar");
        boolean want = false; // los dignos ya no llaman al Mjolnir, solo Thor
        if (has == want) return;
        String action = want ? "add" : "remove";
        for (String root : new String[] {"palladium superpower ", "superpower "}) {
            if (p.server.getCommands().performPrefixedCommand(
                    p.createCommandSourceStack().withPermission(2).withSuppressedOutput(),
                    root + action + " armacontrol:llamar_mjolnir @s") > 0) return;
        }
    }

    // Sentry, Hulk y Superman atrapan el escudo que les lanzan y lo parten
    private static void tickShields() {
        for (Entity shield : new ArrayList<>(SHIELDS)) {
            if (shield.isRemoved() || !(shield.level() instanceof ServerLevel level)) {
                SHIELDS.remove(shield);
                continue;
            }
            CompoundTag data = shield.saveWithoutId(new CompoundTag()).getCompound("KubeJSPersistentData");
            if (data.getInt("Returning") != 0) continue;
            Entity owner = shield instanceof TraceableEntity t ? t.getOwner() : null;
            if (!(owner instanceof ServerPlayer thrower)) continue;

            // Tramo que acaba de recorrer y el que va a recorrer
            Vec3 move = shield.getDeltaMovement();
            Vec3 from = shield.position().subtract(move);
            Vec3 to = shield.position().add(move);
            for (ServerPlayer p : level.players()) {
                if (p == thrower || !p.isAlive() || p.isSpectator()) continue;
                AABB box = p.getBoundingBox().inflate(0.9);
                if (!box.contains(shield.position()) && box.clip(from, to).isEmpty()) continue;
                HitResult wall = level.clip(new ClipContext(shield.position(), p.getEyePosition(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shield));
                if (wall.getType() != HitResult.Type.MISS || !isStrong(p)) continue;
                if (breakShield(shield, data, thrower, p)) {
                    SHIELDS.remove(shield);
                    break;
                }
            }
        }
    }

    // Lee la lista de poderes con el comando de Palladium
    static boolean isStrong(ServerPlayer p) {
        String powers = readPowers(p);
        if (Config.DEBUG.get()) p.sendSystemMessage(Component.literal("[armacontrol] poderes: " + powers));
        return powers.contains("sentry") || powers.contains("hulk") || powers.contains("superman");
    }

    static String readPowers(ServerPlayer p) {
        try {
            // Se pregunta directamente a Palladium qué superpoderes tiene el jugador
            Object ids = Class.forName("net.threetag.palladium.power.SuperpowerUtil")
                    .getMethod("getSuperpowerIds", LivingEntity.class)
                    .invoke(null, p);
            return String.valueOf(ids).toLowerCase();
        } catch (ReflectiveOperationException ex) {
            if (Config.DEBUG.get()) p.sendSystemMessage(Component.literal("[armacontrol] " + ex));
            return "";
        }
    }

    private static boolean breakShield(Entity shield, CompoundTag data, ServerPlayer thrower, ServerPlayer catcher) {
        ItemStack item = ItemStack.of(data.getCompound("SavedShieldItem"));
        if (item.isEmpty()) return false;
        try {
            // Se borra la copia que Powerborne le devolvería al lanzador, para no duplicar
            CompoundTag mine = (CompoundTag) thrower.getClass().getMethod("kjs$getPersistentData").invoke(thrower);
            mine.remove("ThrownShieldItem");
            mine.remove("ActiveThrownShieldUUID");
        } catch (ReflectiveOperationException ex) {
            return false;
        }
        shield.discard();
        giveBroken(catcher, item);
        return true;
    }

    // Entrega el escudo partido a quien lo atrapó
    static void giveBroken(ServerPlayer catcher, ItemStack item) {
        // Desde el 90 % de desgaste Powerborne muestra el escudo partido
        int broken = (int) Math.ceil(item.getMaxDamage() * 0.92);
        if (item.isDamageableItem() || item.getMaxDamage() > 0) {
            item.getOrCreateTag().putInt("Damage", Math.max(broken, item.getDamageValue()));
        }
        ServerLevel level = catcher.serverLevel();
        level.playSound(null, catcher.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 1.5F, 0.7F);
        level.sendParticles(ParticleTypes.CRIT, catcher.getX(), catcher.getY() + 1.2, catcher.getZ(),
                30, 0.4, 0.4, 0.4, 0.2);
        if (catcher.getMainHandItem().isEmpty()) catcher.setItemInHand(InteractionHand.MAIN_HAND, item);
        else if (!catcher.getInventory().add(item)) catcher.drop(item, false);
    }

    // Un digno sin poderes de Thor lanza el Mjolnir: agachado + clic derecho
    @SubscribeEvent
    public static void throwWorthy(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        ItemStack held = e.getItemStack();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(held.getItem());
        if (id == null || !id.toString().equals("powerborne:mjolnir")
                || p.getCooldowns().isOnCooldown(held.getItem()) || !isWorthy(p)) return;
        String powers = readPowers(p);
        if (powers.contains("thor") || powers.contains("thunder")) return; // Thor usa su habilidad

        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(
                new ResourceLocation("palladium", "custom_projectile"));
        ServerLevel level = p.serverLevel();
        Entity w = type == null ? null : type.create(level);
        if (w == null) return;

        CompoundTag saved = held.save(new CompoundTag()); // para devolverlo igual
        CompoundTag backup = new CompoundTag();
        backup.putString("id", id.toString());
        backup.putInt("Count", 1);
        if (held.getTag() != null) backup.putString("tagSnbt", held.getTag().toString());
        try {
            // Copia de seguridad que usa Powerborne si el arma se pierde
            CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
            data.put("MjolnirThrownItem", backup);
        } catch (ReflectiveOperationException ex) {
            return;
        }

        // Mismos datos que usa Powerborne para su proyectil
        Vec3 motion = p.getLookAngle().scale(1.8);
        CompoundTag nbt = new CompoundTag();
        nbt.put("Pos", doubles(p.getX(), p.getY() + 0.8, p.getZ()));
        nbt.put("Motion", doubles(motion.x, motion.y, motion.z));
        nbt.putUUID("Owner", p.getUUID());
        nbt.putFloat("Damage", 10);
        nbt.putFloat("Gravity", 0.01F);
        nbt.putBoolean("DieOnEntityHit", false);
        nbt.putBoolean("DieOnBlockHit", false);
        nbt.putFloat("Size", 0.5F);
        nbt.putInt("Lifetime", 99999);
        nbt.putInt("PreventShooterInteraction", 1);
        ListTag tags = new ListTag();
        tags.add(StringTag.valueOf("powerborne.mjolnir_projectile"));
        nbt.put("Tags", tags);
        CompoundTag kube = new CompoundTag();
        kube.putInt("ReturnTicks", 0);
        kube.putInt("ChargeTime", 20);
        kube.putString("OwnerUUID", p.getStringUUID());
        kube.put("SavedMjolnirItem", saved);
        nbt.put("KubeJSPersistentData", kube);
        CompoundTag look = new CompoundTag();
        look.putString("Type", "renderLayer");
        look.putString("RenderLayer", "powerborne:mjolnir_item");
        ListTag looks = new ListTag();
        looks.add(look);
        nbt.put("Appearances", looks);
        nbt.putString("CommandOnBlockHit", "data merge entity @s {KubeJSPersistentData:{ReturnTicks:1}}");
        nbt.putString("CommandOnEntityHit", "data merge entity @s {KubeJSPersistentData:{ReturnTicks:1}}");
        w.load(nbt);
        if (!level.addFreshEntity(w)) return;

        p.getCooldowns().addCooldown(held.getItem(), 30);
        held.shrink(1);
        p.swing(e.getHand(), true);
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
    }

    private static ListTag doubles(double... values) {
        ListTag list = new ListTag();
        for (double v : values) list.add(DoubleTag.valueOf(v));
        return list;
    }

    private static boolean hasThrown(ServerPlayer p) {
        for (Entity w : FLYING) {
            if (!w.isRemoved() && w instanceof TraceableEntity t && t.getOwner() == p) return true;
        }
        return false;
    }

    // Con el martillo lanzado solo debe quedar una "Call Mjolnir": la lista del suelo se guarda aparte
    private static void hideDoubleCall(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                CompoundTag data = (CompoundTag) p.getClass().getMethod("kjs$getPersistentData").invoke(p);
                boolean thrown = hasThrown(p);
                String from = thrown ? "MjolnirStandLocs" : "ArmaStandStash";
                String to = thrown ? "ArmaStandStash" : "MjolnirStandLocs";
                if (!data.contains(from)) continue;
                CompoundTag moved = data.getCompound(to);
                moved.merge(data.getCompound(from));
                data.put(to, moved);
                data.remove(from);
            } catch (ReflectiveOperationException ex) {
                return;
            }
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        SESSIONS.clear();
        PENDING.clear();
        STANDS.clear();
        SHIELDS.clear();
        FLYING.clear();
    }
}
