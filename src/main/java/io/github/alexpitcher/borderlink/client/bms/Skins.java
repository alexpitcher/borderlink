package io.github.alexpitcher.borderlink.client.bms;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Skin portraits. A player who is online now uses the skin the client already has. For everyone else the client asks Minecraft's own
 * skin service for the profile's textures (the same lookup a player head does), once per player, asynchronously; until that arrives,
 * or if it never does (offline / no account), the default skin for that id is shown. Nothing is stored on the server and the server is
 * never asked: only the client, for people it is already looking at.
 */
final class Skins {

    private static final Map<UUID, ResourceLocation> CACHE = new HashMap<>();
    private static final Set<UUID> REQUESTED = new HashSet<>();

    private Skins() {}

    static ResourceLocation skin(UUID id, String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(id);
            if (info != null) return info.getSkinLocation();
        }
        ResourceLocation cached = CACHE.get(id);
        if (cached != null) return cached;
        if (REQUESTED.add(id) && !name.isEmpty()) {
            try {
                SkullBlockEntity.updateGameprofile(new GameProfile(id, name), filled -> {
                    try { CACHE.put(id, mc.getSkinManager().getInsecureSkinLocation(filled)); } catch (RuntimeException ignored) { /* keep the default */ }
                });
            } catch (RuntimeException ignored) { /* no skin service available: the default skin stays */ }
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    /** Draw the face (and hat layer) at {@code size} pixels. */
    static void face(GuiGraphics g, UUID id, String name, int x, int y, int size) {
        PlayerFaceRenderer.draw(g, skin(id, name), x, y, size);
    }
}
