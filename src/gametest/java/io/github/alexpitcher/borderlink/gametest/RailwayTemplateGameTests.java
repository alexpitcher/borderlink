package io.github.alexpitcher.borderlink.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.Init;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * The railway construction templates in {@code schematics/railway} (#86), placed the way a structure block or Create's Schematicannon
 * places them ({@code StructureTemplate.placeInWorld}) on a real server: every block must come out as the template says, and a train
 * three blocks wide must find the space above each rail column empty. Far from every other test, in its own area.
 */
@GameTestHolder(Init.MOD_ID)
@PrefixGameTestTemplate(false)
public class RailwayTemplateGameTests {

    private static final Path DIR = Path.of("..", "schematics", "railway");

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void everyRailwayTemplatePlacesBlockForBlockAndKeepsTheTrainClearance(GameTestHelper h) throws IOException {
        JsonObject index = JsonParser.parseString(Files.readString(DIR.resolve("index.json"))).getAsJsonObject();
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String name : index.keySet()) {
            JsonObject meta = index.getAsJsonObject(name);
            CompoundTag tag = NbtIo.readCompressed(DIR.resolve(name + ".nbt").toFile());
            StructureTemplate template = new StructureTemplate();
            template.load(h.getLevel().holderLookup(Registries.BLOCK), tag);
            BlockPos origin = h.absolutePos(new BlockPos(300 + 24 * n++, 0, 0));
            var size = meta.getAsJsonArray("size");
            for (int x = -2; x < size.get(0).getAsInt() + 2; x++)       // the test area is natural ground: clear the volume first, so only the template's own blocks remain
                for (int y = 0; y < size.get(1).getAsInt() + 6; y++)
                    for (int z = 0; z < size.get(2).getAsInt(); z++) h.getLevel().setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            template.placeInWorld(h.getLevel(), origin, origin, new StructurePlaceSettings(), h.getLevel().getRandom(), 2);

            ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
            int wrong = 0;
            for (Tag b : tag.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag block = (CompoundTag) b;
                ListTag p = block.getList("pos", Tag.TAG_INT);
                BlockPos at = origin.offset(p.getInt(0), p.getInt(1), p.getInt(2));
                String want = palette.getCompound(block.getInt("state")).getString("Name");
                String got = BuiltInRegistries.BLOCK.getKey(h.getLevel().getBlockState(at).getBlock()).toString();
                if (!want.equals(got)) wrong++;
            }
            if (wrong > 0) problems.add(name + ": " + wrong + " blocks differ from the template");

            int railY = meta.get("rail_y").getAsInt();
            for (var rail : meta.getAsJsonArray("rail_x")) {
                for (int z = 0; z < meta.getAsJsonArray("size").get(2).getAsInt(); z++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int y = railY; y < railY + 4; y++) {
                            BlockPos at = origin.offset(rail.getAsInt() + dx, y, z);
                            if (!h.getLevel().getBlockState(at).isAir()) problems.add(name + ": " + h.getLevel().getBlockState(at).getBlock() + " blocks the train at " + (rail.getAsInt() + dx) + "," + y + "," + z);
                        }
                    }
                }
            }
            if (name.startsWith("bridge_truss")) {
                int joined = 0;
                for (int x : new int[] {0, 8}) {
                    for (int y = 2; y <= 7; y++) {
                        for (int z = 0; z < 16; z++) {
                            var state = h.getLevel().getBlockState(origin.offset(x, y, z));
                            if (state.is(Blocks.IRON_BARS) && (state.getValue(IronBarsBlock.NORTH) || state.getValue(IronBarsBlock.SOUTH))) joined++;
                        }
                    }
                }
                if (joined < 40) problems.add(name + ": the truss bars did not join up after placement (" + joined + " joined)");
            }
        }
        if (n < 9) problems.add("expected at least 9 templates in index.json, found " + n);
        if (!problems.isEmpty()) h.fail(String.join("; ", problems.subList(0, Math.min(6, problems.size()))));
        h.succeed();
    }
}
