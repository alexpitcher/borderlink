package io.github.alexpitcher.borderlink.api;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The public API may only expose JDK types, MinecraftServer/ServerPlayer and its own records, so a consumer never needs an internal class. */
class PublicApiSurfaceTest {

    private static final List<Class<?>> API = List.of(BorderLinkApi.class, ApiCountry.class, ApiRegion.class, BorderCrossing.class, ApiControlPoint.class, ApiAdvisory.class, ApiAdvisory.Kind.class, ApiApproval.class, ApiApproval.State.class, ApiApprovalRequest.class);

    private static boolean allowed(Class<?> t) {
        while (t.isArray()) t = t.getComponentType();
        if (t.isPrimitive()) return true;
        String n = t.getName();
        return n.startsWith("java.") || API.contains(t)
                || n.equals("net.minecraft.server.MinecraftServer") || n.equals("net.minecraft.server.level.ServerPlayer");
    }

    @Test
    void signaturesExposeNoInternalTypes() {
        List<String> bad = new ArrayList<>();
        for (Class<?> c : API) {
            for (Method m : c.getDeclaredMethods()) {
                if (!Modifier.isPublic(m.getModifiers())) continue;
                if (!allowed(m.getReturnType())) bad.add(c.getSimpleName() + "." + m.getName() + " returns " + m.getReturnType().getName());
                for (Class<?> p : m.getParameterTypes()) if (!allowed(p)) bad.add(c.getSimpleName() + "." + m.getName() + " takes " + p.getName());
                for (var g : m.getGenericReturnType() instanceof java.lang.reflect.ParameterizedType pt ? pt.getActualTypeArguments() : new java.lang.reflect.Type[0]) {
                    if (g instanceof Class<?> gc && !allowed(gc)) bad.add(c.getSimpleName() + "." + m.getName() + " returns <" + gc.getName() + ">");
                }
            }
            if (c.isRecord()) for (RecordComponent rc : c.getRecordComponents()) if (!allowed(rc.getType())) bad.add(c.getSimpleName() + "." + rc.getName());
        }
        assertEquals(List.of(), bad);
    }
}
