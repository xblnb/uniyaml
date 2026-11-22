package com.uniyaml.core.recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Recipe dependency graph. */
public final class RecipeGraph {

/** Recipe dependency graph. */
    public record Entry(String id, String type, List<String> inputs, List<String> outputs, boolean tagged) {

        public Entry(String id, String type, List<String> inputs, List<String> outputs) {
            this(id, type, inputs, outputs, false);
        }
    }

    private final Map<String, List<String>> producers = new TreeMap<>();
    private final Map<String, List<String>> consumers = new TreeMap<>();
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
                    // Otherwise stained-glass panes look like cycles (each is an input of the other).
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

    public List<String> singleSourceItems() {
        List<String> result = new ArrayList<>();
        producers.forEach((item, recipes) -> {
            if (recipes.size() == 1) {
                result.add(item);
            }
        });
        return result;
    }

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

    public List<String> itemsLosingLastSource(String removedRecipeId) {
        List<String> result = new ArrayList<>();
        producers.forEach((item, recipes) -> {
            if (recipes.size() == 1 && recipes.get(0).equals(removedRecipeId)) {
                result.add(item);
            }
        });
        return result;
    }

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
