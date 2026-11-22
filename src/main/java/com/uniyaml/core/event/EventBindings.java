package com.uniyaml.core.event;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Active event bindings (reload-safe). */
public final class EventBindings {

    public static final EventBindings INSTANCE = new EventBindings();

    private final Map<String, List<EventBinding>> byEvent = new LinkedHashMap<>();

    private EventBindings() {
    }

    // Reload runs off-thread, dispatch on the server thread: one lock, and getters return copies.
    public synchronized void add(EventBinding binding) {
        byEvent.computeIfAbsent(binding.eventId(), key -> new ArrayList<>()).add(binding);
    }

    public synchronized void removeSource(Path source) {
        byEvent.values().forEach(list ->
                list.removeIf(binding -> binding.span().file().equals(source)));
        byEvent.values().removeIf(List::isEmpty);
    }

    public synchronized void clear() {
        byEvent.clear();
    }

    public synchronized List<EventBinding> get(String eventId) {
        return List.copyOf(byEvent.getOrDefault(eventId, List.of()));
    }

    public synchronized Map<String, List<EventBinding>> all() {
        Map<String, List<EventBinding>> snapshot = new LinkedHashMap<>();
        byEvent.forEach((eventId, list) -> snapshot.put(eventId, List.copyOf(list)));
        return snapshot;
    }

    public synchronized int size() {
        return byEvent.values().stream().mapToInt(List::size).sum();
    }
}
