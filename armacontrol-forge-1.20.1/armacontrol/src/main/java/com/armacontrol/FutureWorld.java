package com.armacontrol;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Destruye cada zona nueva del futuro: pasto muerto, ruinas, fuego, cráteres y supervivientes infectados. */
@Mod.EventBusSubscriber(modid = ArmaControl.MODID)
public class FutureWorld {
    private static final Deque<ChunkPos> CHUNKS = new ArrayDeque<>();
    private static final Deque<BlockPos> VILLAGERS = new ArrayDeque<>();
    private static final int FLAGS = 2 | 16; // avisa al cliente sin provocar reacciones en cadena

    @SubscribeEvent
    public static void load(ChunkEvent.Load e) {
        if (e.isNewChunk() && e.getLevel() instanceof ServerLevel level
                && level.dimension() == TimeDevice.FUTURE) {
            CHUNKS.add(e.getChunk().getPos());
        }
    }

    // En el futuro no quedan animales y los aldeanos están infectados
    @SubscribeEvent
    public static void join(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || level.dimension() != TimeDevice.FUTURE
                || e.loadedFromDisk()) return;
        if (e.getEntity() instanceof Villager) {
            VILLAGERS.add(e.getEntity().blockPosition());
            e.setCanceled(true);
        } else if (e.getEntity() instanceof Animal) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ServerLevel level = e.getServer().getLevel(TimeDevice.FUTURE);
        if (level == null) return;
        // Pocas zonas por tick para que no dé tirones
        for (int i = 0; i < 2 && !CHUNKS.isEmpty(); i++) {
            ChunkPos pos = CHUNKS.poll();
            if (level.hasChunk(pos.x, pos.z)) ruin(level, pos);
        }
        BlockPos villager = VILLAGERS.poll();
        if (villager != null && level.isLoaded(villager)) {
            var zombie = EntityType.ZOMBIE_VILLAGER.spawn(level, villager, MobSpawnType.EVENT);
            if (zombie != null) zombie.setPersistenceRequired();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        CHUNKS.clear();
        VILLAGERS.clear();
    }

    private static void ruin(ServerLevel level, ChunkPos chunk) {
        RandomSource random = level.random;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = chunk.getMinBlockX() + dx, z = chunk.getMinBlockZ() + dz;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                for (int y = top; y > top - 24 && y > level.getMinBuildHeight(); y--) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    BlockState next = decay(state, random);
                    if (next != state) level.setBlock(pos, next, FLAGS);
                }
                // Hogueras sueltas sobre el suelo
                if (random.nextInt(350) == 0) ignite(level, x, z);
            }
        }
        int cx = chunk.getMinBlockX() + 4 + random.nextInt(8), cz = chunk.getMinBlockZ() + 4 + random.nextInt(8);
        int roll = random.nextInt(100);
        if (roll < 8) crater(level, cx, cz, 3 + random.nextInt(3));
        else if (roll < 11) capsule(level, cx, cz);
        else if (roll < 17) bones(level, cx, cz);
    }

    private static BlockState decay(BlockState state, RandomSource random) {
        Block block = state.getBlock();
        int roll = random.nextInt(100);
        BlockState air = Blocks.AIR.defaultBlockState();
        if (block == Blocks.GRASS_BLOCK || block == Blocks.PODZOL || block == Blocks.MYCELIUM) {
            return (roll < 60 ? Blocks.COARSE_DIRT : roll < 80 ? Blocks.ROOTED_DIRT : Blocks.DIRT).defaultBlockState();
        }
        if (block == Blocks.FARMLAND || block == Blocks.DIRT_PATH) return Blocks.COARSE_DIRT.defaultBlockState();
        if (state.is(BlockTags.LEAVES)) return roll < 92 ? air : state;
        if (block == Blocks.DEAD_BUSH || block == Blocks.FIRE) return state;
        if (block instanceof BushBlock) return air; // plantas, flores y cultivos
        if (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES)) return roll < 85 ? air : state;
        if (state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS) || block == Blocks.TORCH
                || block == Blocks.WALL_TORCH || block == Blocks.LANTERN) return air;
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_FENCES)) {
            return roll < 30 ? air : roll < 36 ? Blocks.COBWEB.defaultBlockState() : state;
        }
        if (state.is(BlockTags.LOGS)) return roll < 15 ? air : state;
        if (block == Blocks.COBBLESTONE) {
            return roll < 18 ? air : roll < 45 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : state;
        }
        if (block == Blocks.STONE_BRICKS) return roll < 30 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : state;
        return state;
    }

    private static int ground(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
    }

    private static void ignite(ServerLevel level, int x, int z) {
        BlockPos fire = new BlockPos(x, ground(level, x, z), z);
        if (!level.getBlockState(fire).isAir() || !level.getFluidState(fire.below()).isEmpty()) return;
        level.setBlock(fire.below(), Blocks.NETHERRACK.defaultBlockState(), FLAGS);
        level.setBlock(fire, BaseFireBlock.getState(level, fire), FLAGS);
    }

    private static void crater(ServerLevel level, int x, int z, int radius) {
        BlockPos center = new BlockPos(x, ground(level, x, z), z);
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius),
                center.offset(radius, radius, radius))) {
            double distance = Math.sqrt(p.distSqr(center));
            BlockState state = level.getBlockState(p);
            if (state.is(Blocks.BEDROCK) || state.hasBlockEntity()) continue;
            if (distance <= radius - 1) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            } else if (distance <= radius && !state.isAir() && level.random.nextBoolean()) {
                level.setBlock(p, (level.random.nextInt(4) == 0 ? Blocks.MAGMA_BLOCK : Blocks.BLACKSTONE)
                        .defaultBlockState(), FLAGS);
            }
        }
        ignite(level, x, z);
    }

    // Cofre abandonado por un superviviente, con su diario
    private static void capsule(ServerLevel level, int x, int z) {
        BlockPos pos = new BlockPos(x, ground(level, x, z), z);
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return;

        ItemStack diary = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = diary.getOrCreateTag();
        tag.putString("title", "Último diario");
        tag.putString("author", "Un superviviente");
        ListTag pages = new ListTag();
        pages.add(StringTag.valueOf("{\"text\":\"Los héroes dejaron de venir. Primero cayó el cielo, "
                + "después las aldeas.\"}"));
        pages.add(StringTag.valueOf("{\"text\":\"Si vienes del pasado, todavía puedes evitarlo. "
                + "Protege a tu aldea.\"}"));
        tag.put("pages", pages);
        chest.setItem(4, diary);
        chest.setItem(11, new ItemStack(Items.IRON_INGOT, 2 + level.random.nextInt(6)));
        chest.setItem(13, new ItemStack(Items.BREAD, 1 + level.random.nextInt(4)));
        chest.setItem(15, new ItemStack(Items.DIAMOND, 1 + level.random.nextInt(2)));
    }

    private static void bones(ServerLevel level, int x, int z) {
        for (int i = 0; i < 5; i++) {
            int bx = x + level.random.nextInt(5) - 2, bz = z + level.random.nextInt(5) - 2;
            BlockPos pos = new BlockPos(bx, ground(level, bx, bz), bz);
            if (level.getBlockState(pos).isAir()) {
                level.setBlock(pos, (i == 0 ? Blocks.SKELETON_SKULL : Blocks.BONE_BLOCK).defaultBlockState(), FLAGS);
            }
        }
    }
}
