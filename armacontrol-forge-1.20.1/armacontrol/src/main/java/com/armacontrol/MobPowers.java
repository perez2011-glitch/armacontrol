package com.armacontrol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

/** Mobs con poderes. Las habilidades de Powerborne son solo para jugadores, así que aquí se imitan. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class MobPowers {
    private static final String ROLLED = "armacontrol.rolled", TEMP = "armacontrol.temp", PREFIX = "armacontrol.power.";
    private static final List<String> POWERS = List.of(
            "captain_america", "god_of_thunder", "sentry", "spiderman", "hulk", "superman");

    private static class Throw {
        Entity item; ItemStack weapon; int ticks, bounces; boolean back, shield;
        LivingEntity aim; // a quién va ahora
        final Set<LivingEntity> hit = new HashSet<>();
    }

    private static final Set<Mob> ACTIVE = new HashSet<>();
    private static final List<Mob> NEW = new ArrayList<>();
    private static final Map<Mob, Throw> THROWS = new HashMap<>();

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        Entity en = e.getEntity();
        if (en.getTags().contains(TEMP) && e.loadedFromDisk()) {
            e.setCanceled(true); // arma voladora que quedó guardada
            return;
        }
        if (!(en instanceof Mob mob)) return;
        if (power(mob) != null) ACTIVE.add(mob);
        else if (!e.loadedFromDisk() && !mob.getTags().contains(ROLLED)
                && (mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof AbstractPiglin)) {
            NEW.add(mob);
        }
    }

    private static String power(Entity e) {
        for (String p : POWERS) if (e.getTags().contains(PREFIX + p)) return p;
        return null;
    }

    private static ItemStack item(String name) {
        ResourceLocation id = new ResourceLocation("powerborne", name);
        return ForgeRegistries.ITEMS.containsKey(id)
                ? new ItemStack(ForgeRegistries.ITEMS.getValue(id)) : ItemStack.EMPTY;
    }

    private static void equip(Mob mob, EquipmentSlot slot, ItemStack stack) {
        if (stack.isEmpty()) return;
        mob.setItemSlot(slot, stack);
        mob.setDropChance(slot, 0.0F); // no sueltan los objetos
    }

    private static void suit(Mob mob, String name) {
        ItemStack stack = item(name);
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putBoolean("cosmetic", true);
        equip(mob, EquipmentSlot.CHEST, stack);
        mob.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        mob.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
        mob.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
    }

    private static void effect(LivingEntity e, MobEffect type, int level) {
        e.addEffect(new MobEffectInstance(type, -1, level, false, false));
    }

    private static void give(Mob mob, String power) {
        for (String p : POWERS) mob.removeTag(PREFIX + p);
        mob.addTag(ROLLED);
        mob.addTag(PREFIX + power);
        ACTIVE.add(mob);
        effect(mob, MobEffects.FIRE_RESISTANCE, 0);
        effect(mob, MobEffects.DAMAGE_RESISTANCE, 0);
        switch (power) {
            case "captain_america" -> {
                suit(mob, "captain_america_suit");
                equip(mob, EquipmentSlot.MAINHAND, item("vibranium_shield"));
                effect(mob, MobEffects.MOVEMENT_SPEED, 0);
            }
            case "god_of_thunder" -> {
                suit(mob, "thor_suit");
                mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                if (mob.getRandom().nextBoolean()) equip(mob, EquipmentSlot.MAINHAND, item("stormbreaker"));
                effect(mob, MobEffects.DAMAGE_BOOST, 1);
            }
            case "sentry", "superman" -> {
                suit(mob, power + "_suit");
                mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                effect(mob, MobEffects.DAMAGE_BOOST, 1);
                effect(mob, MobEffects.DAMAGE_RESISTANCE, 1);
            }
            case "spiderman" -> {
                suit(mob, "spiderman_suit");
                mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                equip(mob, EquipmentSlot.OFFHAND, item("web_shooters"));
                effect(mob, MobEffects.MOVEMENT_SPEED, 1);
                effect(mob, MobEffects.JUMP, 2);
            }
            default -> { } // Hulk se transforma al recibir daño
        }
    }

    private static int command(Entity e, String text) {
        return e.getServer().getCommands().performPrefixedCommand(
                e.createCommandSourceStack().withPermission(2).withSuppressedOutput(), text);
    }

    private static boolean addSuperpower(Entity e, String power) {
        return command(e, "palladium superpower add powerborne:" + power + " @s") > 0
                || command(e, "superpower add powerborne:" + power + " @s") > 0;
    }

    private static void transform(Mob mob) {
        mob.addTag("armacontrol.smashed");
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(80);
        mob.setHealth(mob.getMaxHealth());
        effect(mob, MobEffects.DAMAGE_BOOST, 3);
        effect(mob, MobEffects.JUMP, 3);
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.setItemSlot(slot, ItemStack.EMPTY);
        addSuperpower(mob, "hulk"); // la apariencia la pone Powerborne
        mob.playSound(SoundEvents.RAVAGER_ROAR, 2.0F, 0.6F);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        for (Mob mob : NEW) {
            if (mob.isRemoved()) continue;
            mob.addTag(ROLLED);
            if (mob.getRandom().nextInt(100) < Config.MOB_CHANCE.get()) {
                give(mob, POWERS.get(mob.getRandom().nextInt(POWERS.size())));
            }
        }
        NEW.clear();
        tickThrows();

        ACTIVE.removeIf(Entity::isRemoved);
        for (Mob mob : ACTIVE) {
            String power = power(mob);
            if (power == null || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) continue;
            if (power.equals("hulk") && !mob.getTags().contains("armacontrol.smashed")
                    && mob.getHealth() < mob.getMaxHealth() * 0.7F) transform(mob);
            if (power.equals("sentry") || power.equals("superman")) mob.fallDistance = 0;

            LivingEntity target = mob.getTarget();
            // Cada mob actúa una vez cada 3 segundos, no todos a la vez
            if (target == null || !target.isAlive() || (mob.tickCount + mob.getId()) % 60 != 0) continue;
            use(level, mob, target, power);
        }
    }

    private static void use(ServerLevel level, Mob mob, LivingEntity target, String power) {
        double distance = mob.distanceTo(target);
        if (distance > 32 || !mob.hasLineOfSight(target)) return;
        Vec3 way = target.position().subtract(mob.position()).normalize();
        switch (power) {
            case "captain_america" -> {
                if (distance > 3) throwWeapon(level, mob);
            }
            case "god_of_thunder" -> {
                if (!mob.getMainHandItem().isEmpty() && mob.getRandom().nextBoolean()) {
                    throwWeapon(level, mob);
                } else if (distance > 4) {
                    LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                    if (bolt == null) return;
                    bolt.moveTo(target.position());
                    level.addFreshEntity(bolt);
                }
            }
            case "sentry", "superman" -> {
                if (distance > 10) {
                    fly(mob, way.scale(1.6).add(0, 0.5, 0)); // vuela hacia el objetivo
                } else {
                    Vec3 eyes = mob.getEyePosition();
                    Vec3 line = target.getEyePosition().subtract(eyes);
                    for (int i = 1; i <= 20; i++) {
                        Vec3 p = eyes.add(line.scale(i / 20.0));
                        level.sendParticles(power.equals("sentry") ? ParticleTypes.END_ROD : ParticleTypes.FLAME,
                                p.x, p.y, p.z, 2, 0.03, 0.03, 0.03, 0);
                    }
                    target.hurt(mob.damageSources().mobAttack(mob), 7.0F);
                    target.setSecondsOnFire(3);
                }
            }
            case "spiderman" -> {
                Vec3 eyes = mob.getEyePosition();
                for (int i = 1; i <= 20; i++) {
                    Vec3 p = eyes.add(target.getEyePosition().subtract(eyes).scale(i / 20.0));
                    level.sendParticles(ParticleTypes.ITEM_SNOWBALL, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                }
                if (distance > 5) {
                    fly(mob, way.scale(1.2).add(0, 0.5, 0)); // se balancea hacia el objetivo
                } else {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 3));
                }
            }
            case "hulk" -> {
                if (!mob.getTags().contains("armacontrol.smashed")) return;
                if (distance > 6) {
                    fly(mob, way.scale(1.3).add(0, 0.8, 0));
                } else {
                    level.sendParticles(ParticleTypes.EXPLOSION, mob.getX(), mob.getY(), mob.getZ(), 6, 2, 0.2, 2, 0);
                    level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1, 0.7F);
                    target.hurt(mob.damageSources().mobAttack(mob), 8.0F);
                    fly(target, way.scale(1.2).add(0, 0.7, 0));
                }
            }
            default -> { }
        }
    }

    private static void fly(LivingEntity e, Vec3 velocity) {
        e.setDeltaMovement(velocity);
        e.hurtMarked = true;
        e.hasImpulse = true;
    }

    // El mismo proyectil, modelo y estelas que usa Powerborne, pero movido por este mod
    private static Entity shieldProjectile(ServerLevel level, Mob mob, ItemStack weapon) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(
                new ResourceLocation("palladium", "custom_projectile"));
        Entity e = type == null ? null : type.create(level);
        if (e == null) return null;
        e.setPos(mob.getX(), mob.getEyeY() - 0.2, mob.getZ());

        ListTag looks = new ListTag();
        CompoundTag model = new CompoundTag();
        model.putString("Type", "item");
        model.put("Item", weapon.save(new CompoundTag()));
        looks.add(model);
        for (String name : new String[] {"powerborne:shield_trail", "powerborne:shield_trail2"}) {
            CompoundTag trail = new CompoundTag();
            trail.putString("Type", "trail");
            trail.putString("Trail", name);
            looks.add(trail);
        }
        CompoundTag nbt = e.saveWithoutId(new CompoundTag());
        nbt.put("Appearances", looks);
        nbt.putFloat("Damage", 0);
        nbt.putFloat("Gravity", 0);
        nbt.putFloat("Size", -0.3F);
        nbt.putInt("Lifetime", 99999);
        nbt.putBoolean("DieOnEntityHit", false);
        nbt.putBoolean("DieOnBlockHit", false);
        nbt.putInt("PreventShooterInteraction", 1);
        e.load(nbt);
        if (e instanceof Projectile projectile) projectile.setOwner(mob);
        return e;
    }

    private static void throwWeapon(ServerLevel level, Mob mob) {
        ItemStack weapon = mob.getMainHandItem();
        if (weapon.isEmpty() || mob.getTarget() == null || THROWS.containsKey(mob)) return;
        Throw t = new Throw();
        t.weapon = weapon.copy();
        t.aim = mob.getTarget();
        t.shield = "captain_america".equals(power(mob));
        if (t.shield) t.item = shieldProjectile(level, mob, weapon);
        if (t.item == null) { // el hacha sale como objeto
            ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getEyeY() - 0.4, mob.getZ(),
                    new ItemStack(net.minecraft.world.item.Items.STICK), 0, 0, 0);
            drop.setNeverPickUp();
            drop.setUnlimitedLifetime();
            drop.noPhysics = true;
            t.item = drop;
        }
        t.item.setNoGravity(true);
        t.item.addTag(TEMP);
        level.addFreshEntity(t.item);
        // El arma se pone después, para que Powerborne no la deje como copia en el suelo
        if (t.item instanceof ItemEntity flyingItem) flyingItem.setItem(weapon.copy());
        mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        mob.playSound(SoundEvents.TRIDENT_THROW, 1.0F, 1.0F);
        THROWS.put(mob, t);
    }

    private static void finish(Mob mob, Throw t) {
        t.item.discard();
        if (!mob.isRemoved()) equip(mob, EquipmentSlot.MAINHAND, t.weapon);
    }

    // Sentry, Hulk y Superman atrapan el escudo del mob y lo parten: el mob se queda sin él
    private static boolean caught(Throw t, Vec3 from, Vec3 to) {
        if (!(t.item.level() instanceof ServerLevel level)) return false;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            AABB box = p.getBoundingBox().inflate(0.9);
            if (!box.contains(to) && box.clip(from, to).isEmpty()) continue;
            if (!ServerControl.isStrong(p)) continue;
            t.item.discard();
            ServerControl.giveBroken(p, t.weapon);
            return true;
        }
        return false;
    }

    // Rebota hacia otro jugador cercano
    private static LivingEntity nextAim(Throw t) {
        if (!t.shield || t.bounces >= 2) return null;
        for (ServerPlayer p : ((ServerLevel) t.item.level()).players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && !t.hit.contains(p)
                    && p.distanceToSqr(t.item) < 100) return p;
        }
        return null;
    }

    private static void tickThrows() {
        for (Mob mob : new ArrayList<>(THROWS.keySet())) {
            Throw t = THROWS.get(mob);
            if (!t.aim.isAlive() || t.aim.level() != t.item.level() || ++t.ticks > 30) t.back = true;
            if (!mob.isAlive() || mob.level() != t.item.level() || t.item.isRemoved() || t.ticks > 80) {
                finish(mob, t);
                THROWS.remove(mob);
                continue;
            }
            Vec3 at = t.item.position();
            Vec3 goal = t.back ? mob.getEyePosition() : t.aim.getEyePosition().add(0, -0.4, 0);
            Vec3 way = goal.subtract(at);
            if (t.back && way.length() < 1.4) {
                finish(mob, t);
                THROWS.remove(mob);
                continue;
            }
            Vec3 next = at.add(way.normalize().scale(Math.min(1.4, way.length())));
            if (t.shield && !t.back) {
                if (caught(t, at, next)) {
                    THROWS.remove(mob);
                    continue;
                }
                if (t.item.level().clip(new ClipContext(at, next, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, t.item)).getType() != HitResult.Type.MISS) {
                    t.back = true; // chocó con una pared
                    t.item.playSound(SoundEvents.SHIELD_BLOCK, 1.0F, 1.2F);
                    continue;
                }
            }
            if (!t.back && goal.distanceTo(next) < 1.2) {
                t.aim.hurt(mob.damageSources().mobAttack(mob), 8.0F);
                t.item.playSound(SoundEvents.SHIELD_BLOCK, 1.0F, 1.0F);
                t.hit.add(t.aim);
                LivingEntity other = nextAim(t);
                if (other == null) t.back = true;
                else {
                    t.aim = other;
                    t.bounces++;
                }
            }
            t.item.setPos(next.x, next.y, next.z);
            t.item.setDeltaMovement(next.subtract(at));
            t.item.hasImpulse = true;
            Entity flying = t.item;
            Network.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> flying),
                    new Network.Pos(flying.getId(), next.x, next.y, next.z));
        }
    }

    // Vial de superhéroe sobre una entidad: le inyecta el poder y queda vacío
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void inject(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer player)
                || !(e.getTarget() instanceof LivingEntity target)) return;
        ItemStack vial = e.getItemStack();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(vial.getItem());
        if (id == null || !id.toString().equals("powerborne:filled_vial") || vial.getTag() == null) return;
        String power = switch (vial.getTag().getString("Contents")) {
            case "super_soldier_serum" -> "captain_america";
            case "golden_sentry_serum" -> "sentry";
            case "kryptonian" -> "superman";
            case "spider_powers" -> "spiderman";
            case "god_of_thunder" -> "god_of_thunder";
            case "gamma_serum" -> "hulk";
            default -> null; // agua, fluido de telaraña, extractor y firestorm no se inyectan
        };
        if (power == null) return;

        if (target instanceof ServerPlayer other) {
            if (ThorSuit.isSentryOff(other)) return; // Sentry apagado sigue siendo Sentry
            if (!addSuperpower(other, power.equals("hulk") ? "hulk_transform" : power)) return;
        } else if (target instanceof Mob mob) {
            give(mob, power);
        } else {
            return;
        }
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        player.serverLevel().playSound(null, target.blockPosition(), SoundEvents.BREWING_STAND_BREW,
                SoundSource.PLAYERS, 1.0F, 1.4F);
        ItemStack empty = item("vial");
        vial.shrink(1);
        if (vial.isEmpty()) player.setItemInHand(e.getHand(), empty);
        else if (!player.getInventory().add(empty)) player.drop(empty, false);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        THROWS.forEach(MobPowers::finish);
        THROWS.clear();
        ACTIVE.clear();
        NEW.clear();
    }
}
