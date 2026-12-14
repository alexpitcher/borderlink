package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.entity.ImmigrationOfficer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class BorderLinkEntities {
    public static final DeferredRegister<EntityType<?>> REGISTER = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, Init.MOD_ID);
    public static final RegistryObject<EntityType<io.github.alexpitcher.console.ConsoleSeat>> SEAT = REGISTER.register("console_seat",
            () -> EntityType.Builder.of(io.github.alexpitcher.console.ConsoleSeat::new, MobCategory.MISC)
                    .sized(.1F, .1F).noSave().noSummon().build(Init.MOD_ID + ":console_seat"));

    /** Never spawned by the world (MISC, no spawn egg): only a booth desk creates one. */
    public static final RegistryObject<EntityType<ImmigrationOfficer>> IMMIGRATION_OFFICER = REGISTER.register("immigration_officer",
            () -> EntityType.Builder.of(ImmigrationOfficer::new, MobCategory.MISC).sized(0.6F, 1.95F).clientTrackingRange(10).updateInterval(3)
                    .fireImmune().build(Init.MOD_ID + ":immigration_officer"));

    private BorderLinkEntities() {}
}
