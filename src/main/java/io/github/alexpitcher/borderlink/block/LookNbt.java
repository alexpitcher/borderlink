package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.model.Look;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** The wire/NBT form of a {@link Look}, for the live displays of readers and kiosks. Reading is defensive: bad data yields a plain look. */
public final class LookNbt {

    private LookNbt() {}

    public static CompoundTag write(Look l) {
        CompoundTag t = new CompoundTag();
        t.putString("name", l.name());
        t.putString("code", l.code());
        t.putInt("colour", l.colour());
        ListTag langs = new ListTag();
        for (String s : l.languages()) langs.add(StringTag.valueOf(s));
        t.put("languages", langs);
        t.putString("pattern", l.flag().pattern().name());
        t.putIntArray("flag", l.flag().colours().stream().mapToInt(Integer::intValue).toArray());
        return t;
    }

    public static Look read(CompoundTag t) {
        try {
            List<String> langs = new ArrayList<>();
            ListTag l = t.getList("languages", Tag.TAG_STRING);
            for (int i = 0; i < l.size() && i < 8; i++) langs.add(l.getString(i));
            List<Integer> colours = new ArrayList<>();
            for (int c : t.getIntArray("flag")) colours.add(c & 0xFFFFFF);
            Flag flag = new Flag(Flag.Pattern.valueOf(t.getString("pattern")), colours.isEmpty() ? List.of(t.getInt("colour") & 0xFFFFFF) : colours);
            return new Look(t.getString("name"), t.getString("code"), t.getInt("colour") & 0xFFFFFF, langs, flag);
        } catch (RuntimeException bad) {
            return null;
        }
    }
}
