package com.ashfall.core.common;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.trait.MachineTrait;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends the {@link SyncToClient} fields of Ashfall's machines when their value changed. GregTech only sends a field that the
 * machine marks by hand at every change; this looks at them once a tick instead. For numbers, booleans, text and other
 * values; something with contents of its own has to be marked where they change.
 */
public final class AutoSync extends MachineTrait {

    private static final Map<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();

    private final Field[] fields;
    private final Object[] sent;
    private TickableSubscription subscription;

    private AutoSync(Field[] fields) {
        this.fields = fields;
        this.sent = new Object[fields.length];
    }

    /** In the constructor of a machine. Does nothing for one without such fields. */
    public static void attach(MetaMachine machine) {
        Field[] fields = FIELDS.computeIfAbsent(machine.getClass(), AutoSync::fieldsOf);
        if (fields.length > 0) machine.attachTrait(new AutoSync(fields));
    }

    private static Field[] fieldsOf(Class<?> machine) {
        List<Field> found = new ArrayList<>();
        for (Class<?> type = machine; type.getName().startsWith("com.ashfall."); type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.isAnnotationPresent(SyncToClient.class)) continue;
                field.setAccessible(true);
                found.add(field);
            }
        }
        return found.toArray(Field[]::new);
    }

    @Override
    public void onMachineLoad() {
        for (int i = 0; i < fields.length; i++) sent[i] = read(fields[i]);
        subscription = subscribeServerTick(subscription, this::check);
    }

    @Override
    public void onMachineUnload() {
        unsubscribe(subscription);
        subscription = null;
    }

    private void check() {
        for (int i = 0; i < fields.length; i++) {
            Object now = read(fields[i]);
            if (Objects.equals(now, sent[i])) continue;
            sent[i] = now;
            getMachine().getSyncDataHolder().markClientSyncFieldDirty(fields[i].getName());
        }
    }

    private Object read(Field field) {
        try {
            return field.get(getMachine());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(Arrays.toString(fields), e);
        }
    }
}
