package com.tvatech.util;

import java.util.function.Supplier;

/**
 * A tiny stand-in for Forge's {@code RegistryObject}.
 *
 * <p>NeoForge registers lazily through {@code DeferredRegister}, so the
 * gameplay classes still call {@code .get()}-shaped holders - but the value is
 * a supplier now: {@link ModContent} wraps every {@code DeferredHolder} in one
 * of these, and the rest of the mod is written against {@code .get()} without
 * caring.</p>
 *
 * @param <T> the registered type (block, item, creative tab, ...)
 */
public final class Reg<T> implements Supplier<T> {

    private final Supplier<T> supplier;

    public Reg(Supplier<T> supplier) {
        this.supplier = supplier;
    }

    @Override
    public T get() {
        return supplier.get();
    }

    @Override
    public String toString() {
        // Only touched before registration for debugging; stay null-safe.
        T value;
        try {
            value = get();
        } catch (RuntimeException e) {
            return "(not registered yet)";
        }
        return String.valueOf(value);
    }
}
