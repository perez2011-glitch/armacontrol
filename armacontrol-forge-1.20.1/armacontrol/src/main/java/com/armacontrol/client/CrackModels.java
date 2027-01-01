package com.armacontrol.client;

import com.armacontrol.ArmaControl;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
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
import net.minecraftforge.forgespi.locating.IModFile;

/**
 * Las grietas van pintadas en la textura del arma, así siguen todas sus animaciones.
 * Se genera en el PC del jugador a partir del Powerborne que tenga instalado.
 */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class CrackModels {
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
        var own = ModList.get().getModFileById(ArmaControl.MODID);
        if (powerborne == null || own == null) return false;
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"armacontrol\"}}");
            textures(root, powerborne.getFile(), own.getFile(), "mjolnir", "mjolnir");
            textures(root, powerborne.getFile(), own.getFile(), "mjolnir_awakened", "mjolnir");
            textures(root, powerborne.getFile(), own.getFile(), "stormbreaker", "stormbreaker");
            for (String name : new String[] {"mjolnir", "mjolnir_item", "stormbreaker", "stormbreaker_projectile"}) {
                layers(root, powerborne.getFile(), name);
            }
            return true;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    // Copia de cada textura: sana, agrietada (1) y muy agrietada (2)
    private static void textures(Path root, IModFile powerborne, IModFile own, String name, String weapon)
            throws IOException {
        Path original = powerborne.findResource("assets", "powerborne", "textures", "models", name + ".png");
        Path out = root.resolve("assets").resolve(ArmaControl.MODID).resolve("textures").resolve("cracked");
        Files.createDirectories(out);
        for (String state : new String[] {"_sana_1", "_sana_2", "_g_1", "_g_2"}) {
            try (InputStream in = Files.newInputStream(original); NativeImage image = NativeImage.read(in)) {
                if (state.startsWith("_g")) {
                    Path cracks = own.findResource("assets", ArmaControl.MODID, "textures", "models",
                            "grietas_" + weapon + "_" + state.charAt(state.length() - 1) + ".png");
                    try (InputStream lines = Files.newInputStream(cracks); NativeImage over = NativeImage.read(lines)) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            for (int y = 0; y < image.getHeight(); y++) {
                                int color = over.getPixelRGBA(x * over.getWidth() / image.getWidth(),
                                        y * over.getHeight() / image.getHeight());
                                if ((color >>> 24) > 0) image.setPixelRGBA(x, y, color | 0xFF000000);
                            }
                        }
                    }
                }
                image.writeToFile(out.resolve(name + state + ".png"));
            }
        }
    }

    // Mismas capas y animaciones que Powerborne, pero la textura depende de las grietas del arma
    private static void layers(Path root, IModFile powerborne, String file) throws IOException {
        Path original = powerborne.findResource("assets", "powerborne", "palladium", "render_layers", file + ".json");
        if (!Files.exists(original)) return;
        String text = Files.readString(original, StandardCharsets.UTF_8).replace("\uFEFF", "");
        JsonObject json = JsonParser.parseString(text).getAsJsonObject();
        String item = "powerborne:" + (file.startsWith("mjolnir") ? "mjolnir" : "stormbreaker");

        JsonArray list = new JsonArray();
        if (json.has("layers")) list = json.getAsJsonArray("layers");
        else list.add(json);
        for (JsonElement element : list) change(element.getAsJsonObject(), item);

        Path out = root.resolve("assets").resolve("powerborne").resolve("palladium").resolve("render_layers");
        Files.createDirectories(out);
        Files.writeString(out.resolve(file + ".json"), json.toString());
    }

    private static void change(JsonObject layer, String item) {
        if (!layer.has("texture") || layer.has("render_type")
                && layer.get("render_type").getAsString().equals("glow")) return;
        JsonElement texture = layer.get("texture");
        JsonObject result = texture.isJsonObject() ? texture.getAsJsonObject() : new JsonObject();
        String base = texture.isJsonObject() ? result.get("base").getAsString() : texture.getAsString();
        String prefix = "powerborne:textures/models/";
        if (!base.startsWith(prefix) || !base.endsWith(".png")) return;
        String name = base.substring(prefix.length(), base.length() - 4);
        if (!name.equals("#skin") && !name.equals("mjolnir") && !name.equals("stormbreaker")) return;

        String model = layer.has("model") ? layer.get("model").toString() : "";
        String slot = model.contains("left") ? "offhand" : "mainhand";
        JsonObject variables = result.has("variables") ? result.getAsJsonObject("variables") : new JsonObject();
        variables.add("grieta", variable(slot, item, "acCracked", "_g", "_sana"));
        variables.add("nivel", variable(slot, item, "acBadly", "_2", "_1"));

        result.addProperty("type", "palladium:default");
        result.addProperty("base", ArmaControl.MODID + ":textures/cracked/" + name + "#grieta#nivel.png");
        result.add("variables", variables);
        layer.add("texture", result);
    }

    private static JsonObject variable(String slot, String item, String flag, String yes, String no) {
        JsonObject nbt = new JsonObject();
        nbt.addProperty("type", "forge:partial_nbt");
        nbt.addProperty("item", item);
        nbt.addProperty("nbt", "{" + flag + ":1b}");
        JsonObject condition = new JsonObject();
        condition.addProperty("type", "palladium:item_in_slot");
        condition.addProperty("slot", slot);
        condition.add("item", nbt);
        JsonArray conditions = new JsonArray();
        conditions.add(condition);

        JsonObject variable = new JsonObject();
        variable.addProperty("type", "palladium:condition");
        variable.add("conditions", conditions);
        variable.addProperty("true_value", yes);
        variable.addProperty("false_value", no);
        return variable;
    }
}
