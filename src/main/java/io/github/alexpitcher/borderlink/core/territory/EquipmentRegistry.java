package io.github.alexpitcher.borderlink.core.territory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Identity of every gate and kiosk. A block entity remembers its own id; this registry decides whether that id is
 * still valid. An id that is already registered at a <em>different</em> position means the block was copied (clone
 * command, structure paste, world-edit): the copy gets a fresh id so two machines never share one identity.
 */
public final class EquipmentRegistry {

    private final Map<UUID, Equipment> byId = new LinkedHashMap<>();
    private Runnable changeListener = () -> {};
    private long version;

    public void setChangeListener(Runnable r) { this.changeListener = r; }

    public Collection<Equipment> all() { return List.copyOf(byId.values()); }

    public Optional<Equipment> get(UUID id) { return Optional.ofNullable(id == null ? null : byId.get(id)); }

    public Optional<Equipment> at(String dimension, int x, int y, int z) {
        for (Equipment e : byId.values()) if (e.sameSpot(dimension, x, y, z)) return Optional.of(e);
        return Optional.empty();
    }

    public int size() { return byId.size(); }

    /** Increases on every change, so holders can notice cheaply that they should re-resolve. */
    public long version() { return version; }

    /** Load from storage without notifying. */
    public void restore(Equipment e) { byId.put(e.id(), e); }

    /**
     * Register equipment standing at a position, returning the record that now describes it.
     *
     * @param type       the equipment type id
     * @param remembered the id the block entity carries (null if it never had one)
     * @param freshId    source of new ids (injected so tests are deterministic)
     */
    public Equipment register(UUID remembered, String type, String dimension, int x, int y, int z, Supplier<UUID> freshId) {
        Optional<Equipment> here = at(dimension, x, y, z);
        if (here.isPresent() && here.get().type().equals(type)) {
            if (remembered == null || remembered.equals(here.get().id())) return here.get();
            // The block entity carries an id that differs from the one registered for this spot (replaced block): keep the registry's.
            return here.get();
        }
        if (here.isPresent()) {            // a different type of machine used to stand here: it is gone
            byId.remove(here.get().id());
        }
        UUID id = remembered;
        Equipment existing = id == null ? null : byId.get(id);
        if (id == null || existing != null) id = freshId.get();   // never seen, or a copy of equipment that lives elsewhere
        while (byId.containsKey(id)) id = freshId.get();
        Equipment e = new Equipment(id, type, dimension, x, y, z);
        byId.put(id, e);
        version++;
        changeListener.run();
        return e;
    }

    /**
     * Something the assignments depend on changed outside this registry (a country was renamed, a lane rule changed):
     * bump the version so every machine re-resolves its assignment the next time it is idle.
     */
    public void touch() {
        version++;
        changeListener.run();
    }

    public void update(Equipment e) {
        if (e.equals(byId.get(e.id()))) return;
        byId.put(e.id(), e);
        version++;
        changeListener.run();
    }

    /** The block is gone. */
    public boolean unregister(UUID id) {
        boolean had = byId.remove(id) != null;
        if (had) {
            version++;
            changeListener.run();
        }
        return had;
    }

    public List<Equipment> ofType(String type) {
        List<Equipment> out = new ArrayList<>();
        for (Equipment e : byId.values()) if (e.type().equals(type)) out.add(e);
        return out;
    }
}
