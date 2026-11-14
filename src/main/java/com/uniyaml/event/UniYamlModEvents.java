package com.uniyaml.event;

import com.uniyaml.UniYaml;
import com.uniyaml.pack.ScriptPackFinder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/**
 * 模组总线上的事件。
 *
 * <p>{@link AddPackFindersEvent} 属于 {@code Bus.MOD}，不能挂在游戏总线的
 * {@link UniYamlEvents} 上。</p>
 */
@EventBusSubscriber(modid = UniYaml.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class UniYamlModEvents {

    private UniYamlModEvents() {
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        ScriptPackFinder.onAddPackFinders(event);
    }
}
