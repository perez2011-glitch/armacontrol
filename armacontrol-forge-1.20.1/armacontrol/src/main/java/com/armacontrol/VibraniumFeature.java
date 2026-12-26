package com.armacontrol;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.minecraftforge.registries.ForgeRegistries;

/** Veta de tamaño 8, igual que la redstone. Si el bloque no existe, no genera nada. */
public class VibraniumFeature extends Feature<NoneFeatureConfiguration> {
    public VibraniumFeature() { super(NoneFeatureConfiguration.CODEC); }

    private static Block find(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl != null && ForgeRegistries.BLOCKS.containsKey(rl) ? ForgeRegistries.BLOCKS.getValue(rl) : null;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> c) {
        Block ore = find(Config.ORE.get());
        if (ore == null) return false;
        Block deep = find(Config.DEEP_ORE.get());
        if (deep == null) deep = ore;
        OreConfiguration cfg = new OreConfiguration(List.of(
                OreConfiguration.target(new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES), ore.defaultBlockState()),
                OreConfiguration.target(new TagMatchTest(BlockTags.DEEPSLATE_ORE_REPLACEABLES), deep.defaultBlockState())), 8);
        return Feature.ORE.place(new FeaturePlaceContext<>(c.topFeature(), c.level(), c.chunkGenerator(),
                c.random(), c.origin(), cfg));
    }
}
