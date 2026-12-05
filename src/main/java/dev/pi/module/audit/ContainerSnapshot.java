package dev.pi.module.audit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ContainerSnapshot(int size, List<String> slots, int totalItems) {

    public ContainerSnapshot {
        slots = Collections.unmodifiableList(new ArrayList<>(slots));
    }

    public boolean sameSlots(ContainerSnapshot other) {
        return other != null && size == other.size() && slots.equals(other.slots);
    }
}