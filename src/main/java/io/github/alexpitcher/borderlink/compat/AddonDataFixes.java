package io.github.alexpitcher.borderlink.compat;

import io.github.alexpitcher.borderlink.Init;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Data fixes for tags and loot tables that third-party mods ship broken, so the game does not drop them when a world loads. It is an
 * always-on, hidden data pack on top of the stack, built from {@code addon_fixes/} in this jar:
 * <ul>
 * <li>{@code fabric:needs_tool_level_1}: Metro Deco lists a block it does not have, which voids the whole tag (nothing else uses it on Forge).</li>
 * <li>{@code forge:traffic_lights}: Saro's Road Signs lists blocks that are not all registered, which voids the tag; every entry is made optional
 * so the ones that exist are tagged again.</li>
 * <li>MTR's {@code train_cargo_loader} and {@code train_cargo_unloader} loot tables name items MTR never registers, so they fail to parse; they
 * are replaced with empty tables.</li>
 * </ul>
 * A datapack cannot be fixed from a resource pack, which is why this is a data pack. It runs on a dedicated server too.
 */
@Mod.EventBusSubscriber(modid = Init.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AddonDataFixes {

    public static final String ID = "borderlink_addon_data_fixes";

    private AddonDataFixes() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.SERVER_DATA) return;
        Path root = ModList.get().getModFileById(Init.MOD_ID).getFile().findResource("addon_fixes");
        if (!Files.isDirectory(root)) {
            Init.LOGGER.warn("[BorderLink] addon_fixes is missing from the mod jar; third-party tag and loot-table errors will not be fixed");
            return;
        }
        e.addRepositorySource(add -> {
            Pack pack = Pack.readMetaAndCreate(ID, Component.literal("BorderLink: add-on data fixes"), true,
                    id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) add.accept(pack);
        });
    }
}
