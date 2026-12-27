package com.armacontrol.vehicles;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Un Mob sin inteligencia: solo se mueve cuando un jugador lo conduce. */
public class Motorcycle extends Mob {
    public Motorcycle(EntityType<? extends Motorcycle> type, Level level) {
        super(type, level);
        setMaxUpStep(1.1F); // sube bloques sin saltar
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes(double speed) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, speed);
    }

    public void face(float yaw) {
        setYRot(yaw);
        yRotO = yaw;
        yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = yaw;
    }

    private ItemStack asItem() {
        return new ItemStack(getType() == Vehicles.CHOPPER.get()
                ? Vehicles.CHOPPER_ITEM.get() : Vehicles.CAP_BIKE_ITEM.get());
    }

    // Clic derecho: subirse. Agachado: guardarla
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isVehicle()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            if (player.isSecondaryUseActive()) {
                if (!player.getInventory().add(asItem())) spawnAtLocation(asItem());
                discard();
            } else {
                player.startRiding(this);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player p ? p : null;
    }

    @Override
    protected void tickRidden(Player rider, Vec3 input) {
        super.tickRidden(rider, input);
        face(rider.getYRot()); // gira hacia donde miras
    }

    @Override
    protected Vec3 getRiddenInput(Player rider, Vec3 input) {
        return new Vec3(0, 0, rider.zza > 0 ? 1 : rider.zza < 0 ? -0.25 : 0);
    }

    @Override
    protected float getRiddenSpeed(Player rider) {
        return (float) getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.5;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (!level().isClientSide && isAlive() && source.getDirectEntity() instanceof Player p && !hasPassenger(p)) {
            if (!p.isCreative()) spawnAtLocation(asItem());
            discard();
            return true;
        }
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity other) {
    }
}
