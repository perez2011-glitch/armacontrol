package com.armacontrol.vehicles;

import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

public class MotorcycleItem extends Item {
    private final Supplier<EntityType<Motorcycle>> type;

    public MotorcycleItem(Supplier<EntityType<Motorcycle>> type) {
        super(new Item.Properties().stacksTo(1));
        this.type = type;
    }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        if (c.getLevel() instanceof ServerLevel level) {
            Motorcycle bike = type.get().spawn(level, c.getClickedPos().relative(c.getClickedFace()),
                    MobSpawnType.SPAWN_EGG);
            if (bike == null) return InteractionResult.FAIL;
            if (c.getPlayer() != null) bike.face(c.getPlayer().getYRot());
            if (c.getPlayer() == null || !c.getPlayer().isCreative()) c.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(c.getLevel().isClientSide);
    }
}
