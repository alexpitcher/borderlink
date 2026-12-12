package io.github.alexpitcher.borderlink.api.event;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import net.minecraftforge.eventbus.api.Event;

import java.util.ArrayList;
import java.util.List;

/**
 * Posted on the Forge event bus whenever the preset list is rebuilt (server start and every data reload). Addon mods
 * subscribe and call {@link #register} to offer ready-made countries next to BorderLink's own. Datapacks can still override
 * or hide anything registered here (see the extension guide).
 *
 * <pre>{@code
 * @SubscribeEvent
 * public static void onPresets(RegisterCountryPresetsEvent e) {
 *     e.register("My Mod", new Country("mymod:aurelia", "Aurelia", "Aurelian", "AUR", 30, true, EntryPolicy.open()));
 * }
 * }</pre>
 */
public class RegisterCountryPresetsEvent extends Event {

    private final List<CountryPreset> registered = new ArrayList<>();

    /** @param source name shown to admins; use your mod's display name */
    public void register(String source, Country country) {
        registered.add(new CountryPreset(country, source));
    }

    public List<CountryPreset> registered() { return List.copyOf(registered); }
}
