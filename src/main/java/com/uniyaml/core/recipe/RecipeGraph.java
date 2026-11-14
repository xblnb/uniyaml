package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 配方拓扑：物品之间的"产出 ← 消耗"图。
 *
 * <p>这是纯数据分析，KubeJS 不提供：能回答"哪些物品没有配方来源""有没有循环依赖"
 * "删掉这条配方会让哪些物品失去唯一来源"。</p>
 *
 * <p>注意用词：结论是<b>配方层</b>的——物品可能还有战利品、交易、世界生成等其他来源，
 * 所以叫"没有配方来源"而不是"不可获得"。</p>
 */
public final class RecipeGraph {

    /** @param tagged 该配方是否含标签类输入（一个输入格展开成多个物品） */
    public record Entry(String id, String type, List<String> inputs, List<String> outputs, boolean tagged) {

        public Entry(String id, String type, List<String> inputs, List<String> outputs) {
            this(id, type, inputs, outputs, false);
        }
    }

    /** 物品 -> 产出它的配方 id 列表 */
    private final Map<String, List<String>> producers = new TreeMap<>();
    /** 物品 -> 消耗它的配方 id 列表 */
    private final Map<String, List<String>> consumers = new TreeMap<>();
    /** 输入物品 -> 输出物品（用于找环） */
    private final Map<String, Set<String>> edges = new TreeMap<>();
    private final List<Entry> entries = new ArrayList<>();

    private RecipeGraph() {
    }

    public static RecipeGraph of(List<Entry> recipes) {
        RecipeGraph graph = new RecipeGraph();
        graph.entries.addAll(recipes);
        for (Entry entry : recipes) {
            for (String output : entry.outputs()) {
                graph.producers.computeIfAbsent(output, key -> new ArrayList<>()).add(entry.id());
            }
            for (String input : entry.inputs()) {
                graph.consumers.computeIfAbsent(input, key -> new ArrayList<>()).add(entry.id());
                if (entry.tagged()) {
                    // 标签输入不建边：一个标签通常包含自己产物的同类物品，
                    // 否则会出现大量"染色玻璃板互为原料"的伪环
                    continue;
                }
                for (String output : entry.outputs()) {
                    graph.edges.computeIfAbsent(input, key -> new TreeSet<>()).add(output);
                }
            }
        }
        return graph;
    }

    public int recipeCount() {
        return entries.size();
    }

    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    public Set<String> producedItems() {
        return producers.keySet();
    }

    public Set<String> consumedItems() {
        return consumers.keySet();
    }

    /** 有配方产出、但没有任何配方消耗的物品（可能是终点产物，也可能是断链）。 */
    public List<String> orphanOutputs(int limit) {
        Set<String> orphans = new TreeSet<>();
        for (String item : producers.keySet()) {
            if (!consumers.containsKey(item)) {
                orphans.add(item);
            }
        }
        return orphans.stream().limit(limit).toList();
    }

    public int orphanOutputCount() {
        int count = 0;
        for (String item : producers.keySet()) {
            if (!consumers.containsKey(item)) {
                count++;
            }
        }
        return count;
    }

    /** 只有一条配方能产出的物品（删除影响面的基础）。 */
    public List<String> singleSourceItems() {
        List<String> result = new ArrayList<>();
        producers.forEach((item, recipes) -> {
            if (recipes.size() == 1) {
                result.add(item);
            }
        });
        return result;
    }

    /** 物品图里的环（强连通分量大小 > 1，或自环）。 */
    public List<List<String>> cycles() {
        Map<String, Integer> index = new LinkedHashMap<>();
        Map<String, Integer> low = new LinkedHashMap<>();
        Set<String> onStack = new LinkedHashSet<>();
        List<String> stack = new ArrayList<>();
        List<List<String>> result = new ArrayList<>();
        int[] counter = {0};

        for (String node : edges.keySet()) {
            if (!index.containsKey(node)) {
                strongConnect(node, index, low, onStack, stack, result, counter);
            }
        }
        return result;
    }

    private void strongConnect(String node, Map<String, Integer> index, Map<String, Integer> low,
                               Set<String> onStack, List<String> stack, List<List<String>> result,
                               int[] counter) {
        index.put(node, counter[0]);
        low.put(node, counter[0]);
        counter[0]++;
        stack.add(node);
        onStack.add(node);

        for (String next : edges.getOrDefault(node, Set.of())) {
            if (!index.containsKey(next)) {
                strongConnect(next, index, low, onStack, stack, result, counter);
                low.put(node, Math.min(low.get(node), low.get(next)));
            } else if (onStack.contains(next)) {
                low.put(node, Math.min(low.get(node), index.get(next)));
            }
        }

        if (low.get(node).equals(index.get(node))) {
            List<String> component = new ArrayList<>();
            String current;
            do {
                current = stack.remove(stack.size() - 1);
                onStack.remove(current);
                component.add(current);
            } while (!current.equals(node));

            if (component.size() > 1) {
                result.add(component);
            } else if (edges.getOrDefault(node, Set.of()).contains(node)) {
                result.add(component);
            }
        }
    }

    /** 删除某条配方后，失去唯一来源的物品。 */
    public List<String> itemsLosingLastSource(String removedRecipeId) {
        List<String> result = new ArrayList<>();
        producers.forEach((item, recipes) -> {
            if (recipes.size() == 1 && recipes.get(0).equals(removedRecipeId)) {
                result.add(item);
            }
        });
        return result;
    }

    /** 按配方过滤条件预演删除影响：命中的配方被移除后，哪些物品失去唯一来源。 */
    public Map<String, List<String>> removalImpact(java.util.Collection<RecipeFilter> filters) {
        Map<String, List<String>> impact = new LinkedHashMap<>();
        for (Entry entry : entries) {
            boolean matched = filters.stream().anyMatch(filter -> filter.matches(view(entry)));
            if (matched) {
                impact.put(entry.id(), itemsLosingLastSource(entry.id()));
            }
        }
        return impact;
    }

    private static RecipeView view(Entry entry) {
        return new RecipeView() {
            @Override
            public String id() {
                return entry.id();
            }

            @Override
            public String type() {
                return entry.type();
            }

            @Override
            public List<String> outputs() {
                return entry.outputs();
            }

            @Override
            public List<String> inputs() {
                return entry.inputs();
            }
        };
    }
}
