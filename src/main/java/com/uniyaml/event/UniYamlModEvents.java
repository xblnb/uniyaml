package com.uniyaml.event;

import com.uniyaml.UniYaml;
import com.uniyaml.pack.ScriptPackFinder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;

@EventBusSubscriber(modid = UniYaml.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class UniYamlModEvents {

    private UniYamlModEvents() {
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        ScriptPackFinder.onAddPackFinders(event);
    }
}
