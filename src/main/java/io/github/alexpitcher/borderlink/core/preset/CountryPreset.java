package io.github.alexpitcher.borderlink.core.preset;

import io.github.alexpitcher.borderlink.core.model.Country;
import java.util.Objects;

/**
 * A ready-made country an admin can add with one click. It is just a {@link Country} definition plus where it came
 * from; adding a preset copies the definition into the world, after which the world's copy is independent.
 *
 * @param source human-readable origin shown in logs and the dashboard tooltip ("datapack", or an addon's name)
 */
public record CountryPreset(Country country, String source) {
    public CountryPreset {
        Objects.requireNonNull(country, "country");
        Objects.requireNonNull(source, "source");
    }

    public String id() { return country.id(); }
}
