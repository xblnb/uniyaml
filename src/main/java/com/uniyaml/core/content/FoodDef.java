package com.uniyaml.core.content;

/**
 * 食物属性。
 *
 * @param nutrition     饥饿值恢复（0–20）
 * @param saturation    饱和度系数（原版常见 0.1–1.0）
 * @param alwaysEdible  饱食时也能吃
 * @param fast          吃得快（像干海带）
 */
public record FoodDef(int nutrition, float saturation, boolean alwaysEdible, boolean fast) {
}
