package com.uniyaml.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.uniyaml.core.contract.ContractLibrary;
import com.uniyaml.core.registry.RegistrySnapshot;
import com.uniyaml.core.topology.TopologyBaseline;

/**
 * 给 KubeJS / 其它模组用的只读数据面 API。
 *
 * <p>KubeJS 侧用法：</p>
 * <pre>
 * const Uni = Java.loadClass('com.uniyaml.api.UniYaml')
 * Uni.hasItem('minecraft:torch')
 * Uni.recipesProducing('minecraft:iron_ingot')
 * Uni.contractFields('create:crushing')
 * </pre>
 *
 * <p>这里全部是<b>查询</b>：不注册、不改数据、不执行代码。行为面继续交给 KubeJS，
 * 我们只提供它拿不到的东西——注册表快照、标签内容、配方图与契约。</p>
 */
public final class UniYaml {

    private UniYaml() {
    }

    public static String version() {
        return "0.1.0";
    }

    /** 快照是否已经加载（没启动过服务端时为空）。 */
    public static boolean loaded() {
        return RegistrySnapshot.INSTANCE.loaded();
    }

    public static List<String> items() {
        return new ArrayList<>(RegistrySnapshot.INSTANCE.items());
    }

    public static List<String> blocks() {
        return new ArrayList<>(RegistrySnapshot.INSTANCE.blocks());
    }

    public static boolean hasItem(String id) {
        return RegistrySnapshot.INSTANCE.hasItem(id);
    }

    public static boolean hasBlock(String id) {
        return RegistrySnapshot.INSTANCE.hasBlock(id);
    }

    /** 标签内容（生成器的数据源；KubeJS 里常需要它）。 */
    public static List<String> tagItems(String tag) {
        return RegistrySnapshot.INSTANCE.tagItems(tag);
    }

    public static List<String> tagBlocks(String tag) {
        return RegistrySnapshot.INSTANCE.tagBlocks(tag);
    }

    public static List<String> recipeIds() {
        List<String> ids = new ArrayList<>();
        TopologyBaseline.INSTANCE.entries().forEach(entry -> ids.add(entry.id()));
        return ids;
    }

    /** 产出某物品的配方 id。 */
    public static List<String> recipesProducing(String item) {
        List<String> ids = new ArrayList<>();
        for (var entry : TopologyBaseline.INSTANCE.entries()) {
            if (entry.outputs().contains(item)) {
                ids.add(entry.id());
            }
        }
        return ids;
    }

    /** 消耗某物品的配方 id。 */
    public static List<String> recipesUsing(String item) {
        List<String> ids = new ArrayList<>();
        for (var entry : TopologyBaseline.INSTANCE.entries()) {
            if (entry.inputs().contains(item)) {
                ids.add(entry.id());
            }
        }
        return ids;
    }

    public static List<String> recipeTypes() {
        return new ArrayList<>(ContractLibrary.INSTANCE.all().keySet());
    }

    public static List<String> contractFields(String typeId) {
        return ContractLibrary.INSTANCE.get(typeId)
                .map(ContractLibrary.Entry::fieldNames)
                .orElse(List.of());
    }

    /** 字段是否必填（KubeJS 里做校验时有用）。 */
    public static boolean isRequired(String typeId, String field) {
        return ContractLibrary.INSTANCE.get(typeId)
                .flatMap(entry -> entry.field(field))
                .map(ContractLibrary.Field::required)
                .orElse(false);
    }

    /** 供调试：一行摘要。 */
    public static String summary() {
        return "UniYAML " + version()
                + " items=" + RegistrySnapshot.INSTANCE.items().size()
                + " blocks=" + RegistrySnapshot.INSTANCE.blocks().size()
                + " recipes=" + TopologyBaseline.INSTANCE.entries().size()
                + " contractTypes=" + ContractLibrary.INSTANCE.typeCount();
    }
}
