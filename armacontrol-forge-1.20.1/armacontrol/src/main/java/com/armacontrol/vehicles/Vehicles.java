package com.armacontrol.vehicles;

import com.armacontrol.ArmaControl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class Vehicles {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ArmaControl.MODID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, ArmaControl.MODID);

    public static final RegistryObject<EntityType<Motorcycle>> CAP_BIKE = entity("moto_capitan");
    public static final RegistryObject<EntityType<Motorcycle>> CHOPPER = entity("chopper");
    public static final RegistryObject<EntityType<Motorcycle>> TRUENO = entity("trueno");
    public static final RegistryObject<EntityType<Motorcycle>> RUTERA = entity("rutera");

    public static final RegistryObject<EntityType<Motorcycle>> CAR = ENTITIES.register("auto_clasico",
            () -> EntityType.Builder.of(Motorcycle::new, MobCategory.MISC)
                    .sized(2.0F, 1.5F).clientTrackingRange(10).build("auto_clasico"));
    public static final RegistryObject<Item> CAR_ITEM =
            ITEMS.register("auto_clasico", () -> new MotorcycleItem(CAR));

    public static final RegistryObject<Item> CAP_BIKE_ITEM =
            ITEMS.register("moto_capitan", () -> new MotorcycleItem(CAP_BIKE));
    public static final RegistryObject<Item> CHOPPER_ITEM =
            ITEMS.register("chopper", () -> new MotorcycleItem(CHOPPER));
    public static final RegistryObject<Item> TRUENO_ITEM =
            ITEMS.register("trueno", () -> new MotorcycleItem(TRUENO));
    public static final RegistryObject<Item> RUTERA_ITEM =
            ITEMS.register("rutera", () -> new MotorcycleItem(RUTERA));

    private static RegistryObject<EntityType<Motorcycle>> entity(String name) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(Motorcycle::new, MobCategory.MISC)
                .sized(1.0F, 1.1F).clientTrackingRange(10).build(name));
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(Vehicles::attributes);
        bus.addListener(Vehicles::tabs);
    }

    private static void attributes(EntityAttributeCreationEvent e) {
        e.put(CAP_BIKE.get(), Motorcycle.attributes(0.45).build());
        e.put(CHOPPER.get(), Motorcycle.attributes(0.40).build());
        e.put(CAR.get(), Motorcycle.attributes(0.50).build());
        e.put(TRUENO.get(), Motorcycle.attributes(0.55).build());
        e.put(RUTERA.get(), Motorcycle.attributes(0.42).build());
    }

    private static void tabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            e.accept(CAP_BIKE_ITEM);
            e.accept(CHOPPER_ITEM);
            e.accept(CAR_ITEM);
            e.accept(TRUENO_ITEM);
            e.accept(RUTERA_ITEM);
        }
    }
}
