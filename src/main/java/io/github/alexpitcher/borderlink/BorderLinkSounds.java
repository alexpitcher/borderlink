package io.github.alexpitcher.borderlink;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/** BorderLink's own equipment sounds (original synthesised audio, see {@code scripts/author/sounds.py}). */
public final class BorderLinkSounds {

    public static final DeferredRegister<SoundEvent> REGISTER = DeferredRegister.create(Registries.SOUND_EVENT, Init.MOD_ID);

    public static final RegistryObject<SoundEvent> SCAN_ACK = sound("scan_ack");
    public static final RegistryObject<SoundEvent> APPROVED = sound("approved");
    public static final RegistryObject<SoundEvent> REFUSED = sound("refused");
    public static final RegistryObject<SoundEvent> DOOR_MOTOR = sound("door_motor");
    public static final RegistryObject<SoundEvent> WELCOME = sound("welcome");
    public static final RegistryObject<SoundEvent> SECURITY_ALARM = sound("security_alarm");
    public static final RegistryObject<SoundEvent> STAMP = sound("stamp");
    public static final RegistryObject<SoundEvent> PAPER_SLIDE = sound("paper_slide");
    public static final RegistryObject<SoundEvent> SCANNER_CHIRP = sound("scanner_chirp");

    private BorderLinkSounds() {}

    private static RegistryObject<SoundEvent> sound(String name) {
        return REGISTER.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(Init.MOD_ID, name)));
    }
}
