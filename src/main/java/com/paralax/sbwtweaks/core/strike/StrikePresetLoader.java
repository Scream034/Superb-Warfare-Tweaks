package com.paralax.sbwtweaks.core.strike;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.paralax.sbwtweaks.SbwTweaks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import javax.annotation.Nonnull;

/**
 * Data-driven resource listener that loads, registers, and updates
 * artillery strike configuration presets from JSON files or internal defaults.
 */
@SuppressWarnings("null")
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class StrikePresetLoader extends SimpleJsonResourceReloadListener {

    private static final String FOLDER = "strike_presets";
    private static final Gson GSON = new GsonBuilder().create();

    private static final Map<String, StrikePresetData> REGISTRY = new LinkedHashMap<>();
    private static final List<StrikePresetData> VISIBLE = new ArrayList<>();

    private StrikePresetLoader() {
        super(GSON, FOLDER);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new StrikePresetLoader());
        SbwTweaks.LOGGER.info("[SBW Tweaks] StrikePresetLoader registered successfully.");
    }

    @Override
    protected void apply(
            @Nonnull Map<ResourceLocation, JsonElement> objects,
            @Nonnull ResourceManager manager,
            @Nonnull ProfilerFiller profiler) {
        REGISTRY.clear();
        VISIBLE.clear();

        loadBuiltinDefaults();

        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            JsonElement element = entry.getValue();
            if (!element.isJsonObject()) {
                SbwTweaks.LOGGER.warn("[SBW Tweaks] Preset {} is not a JsonObject, skipping.",
                        entry.getKey());
                continue;
            }

            String rawPath = entry.getKey().getPath();
            String id = rawPath.contains("/")
                    ? rawPath.substring(rawPath.lastIndexOf('/') + 1)
                    : rawPath;

            try {
                JsonObject json = element.getAsJsonObject();
                StrikePresetData data = StrikePresetData.fromJson(id, json);
                REGISTRY.put(id, data);
                SbwTweaks.LOGGER.debug("[SBW Tweaks] Loaded preset: {} ({})",
                        id, entry.getKey().getNamespace());
            } catch (Exception e) {
                SbwTweaks.LOGGER.error("[SBW Tweaks] Error parsing preset {}: {}",
                        entry.getKey(), e.getMessage());
            }
        }

        REGISTRY.values().stream()
                .filter(p -> !p.hidden)
                .sorted(Comparator.comparing(p -> p.displayName))
                .forEach(VISIBLE::add);

        SbwTweaks.LOGGER.info("[SBW Tweaks] Total presets loaded: {} (visible: {})",
                REGISTRY.size(), VISIBLE.size());
    }

    /**
     * Fallback hardcoded defaults registered if not overridden by datapacks.
     */
    private static void loadBuiltinDefaults() {
        addBuiltin("precise", "☞ Precise", 6, 60, 5.0, "GAUSSIAN", 2, 3, 60, 85, 80, 120, 100, 140, 6.0f, 7.0f, false);
        addBuiltin("rapid", "⚡ Rapid", 24, 80, 10.0, "GAUSSIAN", 4, 6, 50, 70, 50, 70, 70, 90, 5.0f, 6.0f, false);
        addBuiltin("sector_barrage", "⟺ Sector", 18, 120, 20.0, "SECTOR", 3, 5, 55, 80, 60, 80, 80, 110, 6.0f, 8.0f,
                false);
        addBuiltin("ring_barrage", "◎ Ring Barrage", 16, 100, 16.0, "RING", 2, 3, 60, 80, 55, 75, 75, 100, 6.0f, 7.5f,
                false);
        addBuiltin("carpet", "▦ Carpet", 30, 200, 18.0, "CHESS", 5, 7, 65, 90, 55, 70, 80, 100, 5.5f, 7.0f, false);
        addBuiltin("chaos", "✦ Chaos", 20, 150, 22.0, "RANDOM", 1, 8, 40, 100, 40, 100, 60, 120, 4.0f, 9.0f, false);
    }

    private static void addBuiltin(
            String id, String name,
            int shells, int dur, double spread, String pat,
            int wMin, int wMax,
            double hMin, double hMax,
            float dMin, float dMax,
            float edMin, float edMax,
            float rMin, float rMax,
            boolean hidden) {
        JsonObject j = new JsonObject();
        j.addProperty("display_name", name);
        j.addProperty("shell_count", shells);
        j.addProperty("duration_ticks", dur);
        j.addProperty("spread", spread);
        j.addProperty("pattern", pat);
        j.addProperty("waves_min", wMin);
        j.addProperty("waves_max", wMax);
        j.addProperty("spawn_height_min", hMin);
        j.addProperty("spawn_height_max", hMax);
        j.addProperty("damage_min", dMin);
        j.addProperty("damage_max", dMax);
        j.addProperty("explosion_damage_min", edMin);
        j.addProperty("explosion_damage_max", edMax);
        j.addProperty("explosion_radius_min", rMin);
        j.addProperty("explosion_radius_max", rMax);
        j.addProperty("hidden", hidden);
        REGISTRY.putIfAbsent(id, StrikePresetData.fromJson(id, j));
    }

    public static List<StrikePresetData> getVisible() {
        return Collections.unmodifiableList(VISIBLE);
    }

    public static Optional<StrikePresetData> getById(String id) {
        return Optional.ofNullable(REGISTRY.get(id));
    }

    public static StrikePresetData getNext(String currentId) {
        if (VISIBLE.isEmpty())
            return getFallback();
        int idx = -1;
        for (int i = 0; i < VISIBLE.size(); i++) {
            if (VISIBLE.get(i).id.equals(currentId)) {
                idx = i;
                break;
            }
        }
        return VISIBLE.get((idx + 1) % VISIBLE.size());
    }

    public static StrikePresetData getFallback() {
        if (!VISIBLE.isEmpty())
            return VISIBLE.get(0);
        if (!REGISTRY.isEmpty())
            return REGISTRY.values().iterator().next();
        return StrikePresetData.fromJson("fallback", new JsonObject());
    }
}