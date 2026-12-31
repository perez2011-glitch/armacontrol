package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Las grietas necesitan la forma del arma, pero un poco más grande para que el modelo original no las tape.
 * Se genera en el PC del jugador a partir del Powerborne que tenga instalado.
 */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class CrackModels {
    private static final String[] MODELS = {
            "mjolnir_item", "mjolnir", "mjolnir_fp", "stormbreaker_item", "stormbreaker_right"};

    @SubscribeEvent
    public static void packs(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.CLIENT_RESOURCES) return;
        Path root = FMLPaths.GAMEDIR.get().resolve("armacontrol_generado");
        if (!generate(root)) return;
        e.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate("armacontrol_grietas", Component.literal("Grietas de armas"),
                    true, id -> new PathPackResources(id, root, false), PackType.CLIENT_RESOURCES,
                    Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) consumer.accept(pack);
        });
    }

    private static boolean generate(Path root) {
        var powerborne = ModList.get().getModFileById("powerborne");
        if (powerborne == null) return false;
        try {
            Path out = root.resolve("assets").resolve(ArmaControl.MODID).resolve("geo");
            Files.createDirectories(out);
            Files.writeString(root.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"armacontrol\"}}");
            for (String name : MODELS) {
                Path original = powerborne.getFile().findResource("assets", "powerborne", "geo", name + ".geo.json");
                if (!Files.exists(original)) continue;
                String text = Files.readString(original, StandardCharsets.UTF_8).replace("\uFEFF", "");
                JsonObject model = JsonParser.parseString(text).getAsJsonObject();
                inflate(model);
                Files.writeString(out.resolve(name + ".geo.json"), model.toString());
            }
            return true;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    // Agranda cada cubo una fracción de píxel
    private static void inflate(JsonElement element) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(CrackModels::inflate);
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("origin") && object.has("size")) {
                float now = object.has("inflate") ? object.get("inflate").getAsFloat() : 0;
                object.addProperty("inflate", now + 0.06F);
            }
            object.entrySet().forEach(entry -> inflate(entry.getValue()));
        }
    }
}
