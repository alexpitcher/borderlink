package io.github.alexpitcher.borderlink.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Hooks the passport item up to its renderer. Client only; the item references it lazily through {@code initializeClient}. */
public final class PassportItemExtensions implements IClientItemExtensions {

    public static final PassportItemExtensions INSTANCE = new PassportItemExtensions();

    private PassportItemRenderer renderer;

    private PassportItemExtensions() {}

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) {
            Minecraft mc = Minecraft.getInstance();
            renderer = new PassportItemRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
        }
        return renderer;
    }
}
