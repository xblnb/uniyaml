package com.uniyaml.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.registry.RegistrySnapshot;
import com.uniyaml.core.topology.TopologyBaseline;

/** Read-only facade over the content UniYAML generated, for other mods. Reads the last completed reload; never triggers one. */
public final class UniYaml {

    private UniYaml() {
    }

    public static String version() {
        return "0.1.0";
    }

    /** Whether a snapshot exists (empty until the server exported one or the scan ran). */
    public static boolean loaded() {
        return RegistrySnapshot.INSTANCE.loaded();
    }

/** Item ids known to the snapshot. */
    public static List<String> items() {
        return new ArrayList<>(RegistrySnapshot.INSTANCE.items());
    }

/** Block ids known to the snapshot. */
    public static List<String> blocks() {
        return new ArrayList<>(RegistrySnapshot.INSTANCE.blocks());
    }

/** @param id namespaced item id; @return whether the item exists */
    public static boolean hasItem(String id) {
        return RegistrySnapshot.INSTANCE.hasItem(id);
    }

/** @param id namespaced block id; @return whether the block exists */
    public static boolean hasBlock(String id) {
        return RegistrySnapshot.INSTANCE.hasBlock(id);
    }

    /** @param tag namespaced tag id; @return members of the tag */
    public static List<String> tagItems(String tag) {
        return RegistrySnapshot.INSTANCE.tagItems(tag);
    }

    public static List<String> tagBlocks(String tag) {
        return RegistrySnapshot.INSTANCE.tagBlocks(tag);
    }

/** Recipe ids in the baseline. */
    public static List<String> recipeIds() {
        List<String> ids = new ArrayList<>();
        TopologyBaseline.INSTANCE.entries().forEach(entry -> ids.add(entry.id()));
        return ids;
    }

    /** @param item namespaced item id; @return recipes that produce it */
    public static List<String> recipesProducing(String item) {
        List<String> ids = new ArrayList<>();
        for (var entry : TopologyBaseline.INSTANCE.entries()) {
            if (entry.outputs().contains(item)) {
                ids.add(entry.id());
            }
        }
        return ids;
    }

    /** @param item namespaced item id; @return recipes that consume it */
    public static List<String> recipesUsing(String item) {
        List<String> ids = new ArrayList<>();
        for (var entry : TopologyBaseline.INSTANCE.entries()) {
            if (entry.inputs().contains(item)) {
                ids.add(entry.id());
            }
        }
        return ids;
    }

/** Recipe type ids known to the contracts. */
    public static List<String> recipeTypes() {
        return new ArrayList<>(ContractLibrary.INSTANCE.all().keySet());
    }

/** @param typeId recipe type id; @return field names known to the contract */
    public static List<String> contractFields(String typeId) {
        return ContractLibrary.INSTANCE.get(typeId)
                .map(ContractLibrary.Entry::fieldNames)
                .orElse(List.of());
    }

    /** @param typeId recipe type id; @param field field name; @return whether the field is required */
    public static boolean isRequired(String typeId, String field) {
        return ContractLibrary.INSTANCE.get(typeId)
                .flatMap(entry -> entry.field(field))
                .map(ContractLibrary.Field::required)
                .orElse(false);
    }

    /** One-line debug summary of the loaded content. */
    public static String summary() {
        return "UniYAML " + version()
                + " items=" + RegistrySnapshot.INSTANCE.items().size()
                + " blocks=" + RegistrySnapshot.INSTANCE.blocks().size()
                + " recipes=" + TopologyBaseline.INSTANCE.entries().size()
                + " contractTypes=" + ContractLibrary.INSTANCE.typeCount();
    }
}
