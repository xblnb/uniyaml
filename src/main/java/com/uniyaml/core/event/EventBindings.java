package com.uniyaml.core.event;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 已加载的事件绑定。
 *
 * <p>按来源文件记录，单文件重载时只清掉该文件的绑定；全量重载则整体清空后重建。</p>
 */
public final class EventBindings {

    public static final EventBindings INSTANCE = new EventBindings();

    private final Map<String, List<EventBinding>> byEvent = new LinkedHashMap<>();

    private EventBindings() {
    }

    public void add(EventBinding binding) {
        byEvent.computeIfAbsent(binding.eventId(), key -> new ArrayList<>()).add(binding);
    }

    public void removeSource(Path source) {
        byEvent.values().forEach(list ->
                list.removeIf(binding -> binding.span().file().equals(source)));
        byEvent.values().removeIf(List::isEmpty);
    }

    public void clear() {
        byEvent.clear();
    }

    public List<EventBinding> get(String eventId) {
        return List.copyOf(byEvent.getOrDefault(eventId, List.of()));
    }

    public Map<String, List<EventBinding>> all() {
        Map<String, List<EventBinding>> snapshot = new LinkedHashMap<>();
        byEvent.forEach((eventId, list) -> snapshot.put(eventId, List.copyOf(list)));
        return snapshot;
    }

    public int size() {
        return byEvent.values().stream().mapToInt(List::size).sum();
    }
}
