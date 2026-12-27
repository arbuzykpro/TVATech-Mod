package com.tvatech.system;

import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** How one kind of world data is made and read back. */
record Stored<T extends SavedData>(Supplier<T> fresh, Function<CompoundTag, T> load) {

    T in(ServerLevel level, String key) {
        return level.getDataStorage().computeIfAbsent(load, fresh, key);
    }
}
