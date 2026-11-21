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

    // 重载在后台线程、派发在服务端线程：读写都进同一把锁，get 也复制一份再交出去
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
