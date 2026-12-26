package com.armacontrol;

import java.util.List;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.common.ForgeConfigSpec;

public class Config {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.ConfigValue<String> SHIELD, ORE, DEEP_ORE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ENTITIES;
    public static final ForgeConfigSpec.DoubleValue SPEED, TURN, RANGE, CAMERA, SHIELD_Y, SHIELD_Z, SHIELD_SCALE;
    public static final ForgeConfigSpec.IntValue SECONDS;
    public static final ForgeConfigSpec.BooleanValue DEBUG;
    public static final ForgeConfigSpec.EnumValue<ItemDisplayContext> SHIELD_VIEW;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("ids");
        SHIELD = b.comment("ID del escudo (activa F3+H para verlo)").define("escudo", "powerborne:vibranium_shield");
        ENTITIES = b.comment("IDs extra de entidades lanzadas. Las de powerborne con mjolnir/stormbreaker ya se detectan.")
                .defineListAllowEmpty(List.of("entidades"), () -> List.<String>of(), o -> o instanceof String);
        ORE = b.define("mineral", "palladium:vibranium_ore");
        DEEP_ORE = b.define("mineralPizarra", "palladium:deepslate_vibranium_ore");
        DEBUG = b.comment("Muestra en el chat el ID de lo que lanzas agachado").define("debug", false);
        b.pop().push("control");
        SPEED = b.comment("Bloques por tick").defineInRange("velocidad", 1.1, 0.2, 3.0);
        TURN = b.comment("Qué tan rápido gira (1 = instantáneo)").defineInRange("giro", 0.35, 0.05, 1.0);
        RANGE = b.defineInRange("distanciaMaxima", 64.0, 8.0, 128.0);
        SECONDS = b.defineInRange("segundosMaximos", 12, 1, 120);
        CAMERA = b.defineInRange("distanciaCamara", 3.5, 1.0, 10.0);
        b.pop().push("escudoEspalda");
        SHIELD_VIEW = b.comment("FIXED o THIRD_PERSON_RIGHT_HAND (modelo 3D de la mano)")
                .defineEnum("vista", ItemDisplayContext.FIXED);
        SHIELD_Y = b.defineInRange("altura", 0.35, -2.0, 2.0);
        SHIELD_Z = b.defineInRange("separacion", 0.18, -2.0, 2.0);
        SHIELD_SCALE = b.defineInRange("escala", 1.0, 0.1, 4.0);
        b.pop();
        SPEC = b.build();
    }
}
