package com.armacontrol.vehicles;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** Un Mob sin inteligencia: solo se mueve cuando un jugador lo conduce. */
public class Motorcycle extends Mob implements PlayerRideableJumping {
    private float jumpPower; // carga de la barra de salto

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
        // El objeto y la entidad comparten el mismo nombre
        return new ItemStack(ForgeRegistries.ITEMS.getValue(ForgeRegistries.ENTITY_TYPES.getKey(getType())));
    }

    // Clic derecho: subirse. Agachado: guardarla
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // El auto admite un copiloto; guardarlo solo si está vacío
        if (!canAddPassenger(player) || (isVehicle() && player.isSecondaryUseActive())) return InteractionResult.PASS;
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
        if (isControlledByLocalInstance() && onGround() && jumpPower > 0) {
            Vec3 forward = Vec3.directionFromRotation(0, getYRot()).scale(0.6 * jumpPower);
            setDeltaMovement(getDeltaMovement().add(forward.x, 0.45 + 0.55 * jumpPower, forward.z));
            hasImpulse = true;
            jumpPower = 0;
        }
    }

    // Barra de salto como la de los caballos: mantén Espacio y suelta
    @Override
    public void onPlayerJump(int power) {
        jumpPower = power >= 90 ? 1.0F : 0.4F + 0.4F * power / 90.0F;
    }

    @Override
    public boolean canJump() {
        return true;
    }

    @Override
    public void handleStartJump(int power) {
        playSound(net.minecraft.sounds.SoundEvents.HORSE_JUMP, 0.6F, 0.6F);
    }

    @Override
    public void handleStopJump() {
    }

    @Override
    protected Vec3 getRiddenInput(Player rider, Vec3 input) {
        return new Vec3(0, 0, rider.zza > 0 ? 1 : rider.zza < 0 ? -0.25 : 0);
    }

    @Override
    protected float getRiddenSpeed(Player rider) {
        return (float) getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    private boolean isCar() {
        return getType() == Vehicles.CAR.get();
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < (isCar() ? 2 : 1);
    }

    @Override
    public double getPassengersRidingOffset() {
        return isCar() ? 0.25 : 0.5;
    }

    // En el auto: conductor a la izquierda y copiloto a la derecha
    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (!isCar()) {
            super.positionRider(passenger, move);
            return;
        }
        double side = getPassengers().indexOf(passenger) == 0 ? 0.42 : -0.42;
        Vec3 offset = new Vec3(side, 0, -0.2).yRot(-getYRot() * ((float) Math.PI / 180F));
        move.accept(passenger, getX() + offset.x,
                getY() + getPassengersRidingOffset() + passenger.getMyRidingOffset(), getZ() + offset.z);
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
