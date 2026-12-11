package com.luckgoose.goosecurios.config;

import com.google.common.collect.ImmutableList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones.Milestone;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.util.thread.EffectiveSide;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * lovin的愤怒 JSON 配置。
 */
public final class LovinsWrathConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(LovinsWrathConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Gson COMPACT_GSON = new Gson();
    private static final String CONFIG_DIR = "goose/goose-curios";
    private static final String CONFIG_FILE = "lovins-wrath.json";
    private static final int DEFAULT_TARGET_POINTS = 1;

    private static final String DEFAULT_JSON = """
            {
              "initial_wrath": 0,
              "block_irons_spells_damage": false,

              "allowed_curios": [],

              "allowed_weapons": [
                "minecraft:diamond_sword"
              ],

              "allowed_armor": [
                "minecraft:leather_helmet",
                "minecraft:leather_chestplate",
                "minecraft:leather_leggings",
                "minecraft:leather_boots"
              ],

              "growth_targets": [
                { "id": "minecraft:zombie", "kills": 10, "wrath": 1 },
                { "id": "minecraft:skeleton", "kills": 10, "wrath": 1 },
                { "id": "minecraft:slime", "kills": 10, "wrath": 1 },
                { "id": "minecraft:ender_dragon", "kills": 1, "wrath": 25 },
                { "id": "minecraft:wither", "kills": 1, "wrath": 25 },
                { "id": "minecraft:warden", "kills": 1, "wrath": 25 }
              ],

              "attribute_bonus": {
                "custom": [
                  {
                    "id": "minecraft:generic.armor",
                    "label": "护甲",
                    "base_percent": 1000.0,
                    "per_wrath_percent": 500.0,
                    "max_percent": -1,
                    "operation": "multiply_base"
                  },
                  {
                    "id": "minecraft:generic.armor_toughness",
                    "label": "盔甲韧性",
                    "base_percent": 1000.0,
                    "per_wrath_percent": 500.0,
                    "max_percent": -1,
                    "operation": "multiply_base"
                  },
                  {
                    "id": "minecraft:generic.max_health",
                    "label": "最大生命值",
                    "base_percent": 1000.0,
                    "per_wrath_percent": 500.0,
                    "max_percent": -1,
                    "operation": "multiply_base"
                  },
                  {
                    "id": "minecraft:generic.knockback_resistance",
                    "label": "击退抗性",
                    "base_percent": 1000.0,
                    "per_wrath_percent": 500.0,
                    "max_percent": -1,
                    "operation": "multiply_base"
                  }
                ]
              }
            }
            """;

    private static volatile ConfigData cachedConfig;
    private static volatile ConfigData remoteConfig;

    private LovinsWrathConfig() {
    }

    public static synchronized void load() {
        if (cachedConfig != null) {
            return;
        }
        Path path = configPath();
        ConfigData loaded = readConfig(path);
        if (loaded == null) {
            loaded = new ConfigData();
        }
        try {
            loaded.prepare();
        } catch (RuntimeException e) {
            LOGGER.warn("Invalid Lovin's Wrath config; disabling growth and attribute bonuses: {}", path, e);
            loaded = new ConfigData();
            loaded.prepare();
        }
        cachedConfig = loaded;
    }

    public static Path configPath() {
        return FMLPaths.CONFIGDIR.get().resolve(CONFIG_DIR).resolve(CONFIG_FILE);
    }

    /** Explicit administrator action only; never called by a tick or config getter. */
    public static synchronized boolean reload() {
        return reload(configPath());
    }

    static synchronized boolean reload(Path path) {
        ConfigData candidate = readConfig(path);
        if (candidate == null) {
            return false;
        }
        try {
            candidate.prepare();
            candidate.attribute_bonus.attributes();
            cachedConfig = candidate;
            return true;
        } catch (RuntimeException e) {
            LOGGER.warn("Invalid Lovin's Wrath reload; retaining previous rules: {}", path, e);
            return false;
        }
    }

    public static boolean blockIronsSpellsDamage() {
        return config().block_irons_spells_damage;
    }

    public static int initialWrath() {
        return config().initial_wrath;
    }

    public static boolean isAllowedCurio(ItemStack stack) {
        return !stack.isEmpty() && config().allowedCurios.matches(stack);
    }

    public static boolean isAllowedWeapon(ItemStack stack) {
        return !stack.isEmpty() && config().allowedWeapons.matches(stack);
    }

    public static boolean isAllowedArmor(ItemStack stack) {
        return !stack.isEmpty() && config().allowedArmor.matches(stack);
    }

    public static List<GrowthTarget> growthTargets() {
        return config().growthTargets;
    }

    public static GrowthTarget growthTargetByKey(String key) {
        return key == null ? null : config().growthByKey.get(key);
    }

    public static List<GrowthTarget> matchingGrowthTargets(EntityType<?> type) {
        ConfigData current = config();
        List<GrowthTarget> exact = current.growthById.getOrDefault(EntityType.getKey(type), List.of());
        List<GrowthTarget> combined = null;
        // Match tags against the current registry contents so datapack reloads
        // cannot leave behind cached positive or negative tag matches.
        for (GrowthTarget target : current.growthByTag) {
            if (target.matches(type)) {
                if (combined == null) {
                    combined = new ArrayList<>(exact);
                }
                combined.add(target);
            }
        }
        return combined == null ? exact : List.copyOf(combined);
    }

    public static AttributeBonus attributeBonus() {
        return config().attribute_bonus;
    }

    public static List<ConfiguredAttribute> attributes() {
        return attributeBonus().attributes();
    }

    public static String revision() {
        return config().revision;
    }

    public static int milestoneCount() {
        return config().milestoneCount;
    }

    public static List<String> allowedCurios() {
        return List.copyOf(config().allowed_curios);
    }

    public static List<String> allowedWeapons() {
        return List.copyOf(config().allowed_weapons);
    }

    public static List<String> allowedArmor() {
        return List.copyOf(config().allowed_armor);
    }

    public static String serverJson() {
        return cachedConfig.syncJson;
    }

    public static void acceptServerConfig(String json) {
        try {
            ConfigData parsed = GSON.fromJson(json, ConfigData.class);
            if (parsed != null) {
                parsed.prepare();
                remoteConfig = parsed;
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Ignoring invalid server Lovin's Wrath config", e);
        }
    }

    public static void clearServerConfig() {
        remoteConfig = null;
    }

    private static ConfigData config() {
        ConfigData remote = remoteConfig;
        if (remote != null && EffectiveSide.get().isClient()) {
            return remote;
        }
        return java.util.Objects.requireNonNull(cachedConfig, "Lovin's Wrath config must be loaded during mod initialization");
    }

    private static ConfigData readConfig(Path path) {
        try {
            if (Files.notExists(path)) {
                Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(path, DEFAULT_JSON, StandardCharsets.UTF_8);
            }

            String json = Files.readString(path, StandardCharsets.UTF_8);
            if (json.length() > 262144) {
                throw new IOException("Config exceeds the 262144 character sync limit");
            }
            ConfigData parsed = GSON.fromJson(json, ConfigData.class);
            return parsed;
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("Failed to read Lovin's Wrath config: {}", path, e);
            return null;
        }
    }

    private static double sanitize(double value) {
        return Double.isFinite(value) ? value : 0.0D;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static ResourceLocation parseId(String entry) {
        String id = trimToEmpty(entry);
        if (id.startsWith("#")) {
            id = id.substring(1).trim();
        }
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    private static boolean isTagEntry(String entry) {
        return trimToEmpty(entry).startsWith("#");
    }

    private static AttributeModifier.Operation operationValue(String value) {
        return switch (trimToEmpty(value).toLowerCase(Locale.ROOT)) {
            case "addition", "add" -> AttributeModifier.Operation.ADDITION;
            case "multiply_total", "multiply" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
            default -> AttributeModifier.Operation.MULTIPLY_BASE;
        };
    }

    private static final class ConfigData {
        private int initial_wrath = 0;
        private boolean block_irons_spells_damage = false;
        private List<String> allowed_curios = new ArrayList<>();
        private List<String> allowed_weapons = defaultAllowedWeapons();
        private List<String> allowed_armor = defaultAllowedArmor();
        private List<JsonElement> growth_targets = new ArrayList<>();
        private AttributeBonus attribute_bonus = new AttributeBonus();

        private transient ItemMatcher allowedCurios = ItemMatcher.empty();
        private transient ItemMatcher allowedWeapons = ItemMatcher.empty();
        private transient ItemMatcher allowedArmor = ItemMatcher.empty();
        private transient List<GrowthTarget> growthTargets = List.of();
        private transient Map<ResourceLocation, List<GrowthTarget>> growthById = Map.of();
        private transient Map<String, GrowthTarget> growthByKey = Map.of();
        private transient List<GrowthTarget> growthByTag = List.of();
        private transient int milestoneCount;
        private transient String revision = "";
        private transient String syncJson = "";

        private void prepare() {
            initial_wrath = Math.max(0, initial_wrath);
            allowed_curios = allowed_curios == null ? new ArrayList<>() : allowed_curios;
            allowed_weapons = allowed_weapons == null ? new ArrayList<>() : allowed_weapons;
            allowed_armor = allowed_armor == null ? new ArrayList<>() : allowed_armor;
            allowed_curios.removeIf(java.util.Objects::isNull);
            allowed_weapons.removeIf(java.util.Objects::isNull);
            allowed_armor.removeIf(java.util.Objects::isNull);
            growth_targets = growth_targets == null ? new ArrayList<>() : growth_targets;
            attribute_bonus = attribute_bonus == null ? new AttributeBonus() : attribute_bonus;

            allowedCurios = ItemMatcher.parse(allowed_curios);
            allowedWeapons = ItemMatcher.parse(allowed_weapons);
            allowedArmor = ItemMatcher.parse(allowed_armor);
            growthTargets = parseGrowthTargets(growth_targets);
            Map<ResourceLocation, List<GrowthTarget>> byId = new LinkedHashMap<>();
            Map<String, GrowthTarget> byKey = new LinkedHashMap<>(growthTargets.size() * 2);
            List<GrowthTarget> byTag = new ArrayList<>();
            for (GrowthTarget target : growthTargets) {
                byKey.put(target.key(), target);
                if (target.tag()) {
                    byTag.add(target);
                } else {
                    byId.put(target.id(), List.of(target));
                }
            }
            growthById = Map.copyOf(byId);
            growthByKey = Map.copyOf(byKey);
            growthByTag = List.copyOf(byTag);
            attribute_bonus.prepare();
            int totalMilestones = 0;
            for (int i = 0, n = growthTargets.size(); i < n; i++) {
                totalMilestones += growthTargets.get(i).milestones().size();
            }
            milestoneCount = totalMilestones;
            syncJson = COMPACT_GSON.toJson(this);
            if (syncJson.length() > 262144) {
                throw new IllegalArgumentException("Prepared config exceeds the network sync limit");
            }
            revision = UUID.nameUUIDFromBytes(syncJson.getBytes(StandardCharsets.UTF_8)).toString();
        }

        private static ArrayList<String> defaultAllowedWeapons() {
            return new ArrayList<>(List.of("minecraft:diamond_sword"));
        }

        private static ArrayList<String> defaultAllowedArmor() {
            return new ArrayList<>(List.of(
                    "minecraft:leather_helmet",
                    "minecraft:leather_chestplate",
                    "minecraft:leather_leggings",
                    "minecraft:leather_boots"));
        }
    }

    public static final class AttributeBonus {
        private List<AttributeEntry> custom = new ArrayList<>();

        private transient volatile List<ConfiguredAttribute> attributes;

        private void prepare() {
            custom = custom == null ? new ArrayList<>() : custom;
            attributes = null;
        }

        private List<ConfiguredAttribute> resolveAttributes() {
            ImmutableList.Builder<ConfiguredAttribute> builder = ImmutableList.builder();
            Set<UUID> seen = new HashSet<>();
            for (AttributeEntry entry : custom) {
                ConfiguredAttribute configured = entry == null ? null : entry.resolve();
                if (configured != null && seen.add(configured.uuid())) {
                    builder.add(configured);
                }
            }
            return builder.build();
        }

        public List<ConfiguredAttribute> attributes() {
            // Config loads during mod construction, before mod attributes are registered.
            List<ConfiguredAttribute> local = attributes;
            if (local != null) {
                return local;
            }
            synchronized (this) {
                local = attributes;
                if (local == null) {
                    local = resolveAttributes();
                    attributes = local;
                }
                return local;
            }
        }
    }

    public record AttributeScale(double basePercent,
                                 double perWrathPercent,
                                 double maxPercent,
                                 AttributeModifier.Operation operation) {
        public boolean hasLimit() {
            return maxPercent >= 0.0D;
        }

        public double limit() {
            return Math.max(0.0D, maxPercent);
        }

        public double value(int wrath) {
            double value = Math.min(Double.MAX_VALUE, basePercent + Math.max(0, wrath) * perWrathPercent);
            return hasLimit() ? Math.min(value, limit()) : value;
        }

        public String format(double value) {
            return String.format(Locale.ROOT, operation == AttributeModifier.Operation.ADDITION ? "%.2f" : "%.2f%%", value);
        }

        public String formatLimit() {
            return hasLimit() ? format(limit()) : "∞";
        }
    }

    private static final class AttributeEntry {
        private String id = "";
        private String label = "";
        private Double base_percent;
        private Double per_wrath_percent;
        private Double max_percent;
        private Double base_value;
        private Double per_wrath_value;
        private Double max_value;
        private String operation = "multiply_base";

        private AttributeEntry() {
        }

        private ConfiguredAttribute resolve() {
            ResourceLocation resourceLocation = ResourceLocation.tryParse(trimToEmpty(id));
            if (resourceLocation == null) {
                return null;
            }

            Attribute attribute = ForgeRegistries.ATTRIBUTES.getValue(resourceLocation);
            if (attribute == null) {
                return null;
            }

            AttributeModifier.Operation parsedOperation = operationValue(operation);
            boolean addition = parsedOperation == AttributeModifier.Operation.ADDITION;
            AttributeScale scale = new AttributeScale(
                    Math.max(0.0D, resolveValue(addition ? base_value : null, base_percent, addition ? 0.0D : 1000.0D)),
                    Math.max(0.0D, resolveValue(addition ? per_wrath_value : null, per_wrath_percent, addition ? 0.0D : 500.0D)),
                    resolveValue(addition ? max_value : null, max_percent, -1.0D),
                    parsedOperation);
            return ConfiguredAttribute.of(
                    resourceLocation,
                    attribute,
                    labelComponent(attribute),
                    scale,
                    UUID.nameUUIDFromBytes(("goose_curios:lovins_wrath:custom:" + resourceLocation + ":" + scale.operation().name().toLowerCase(Locale.ROOT))
                            .getBytes(StandardCharsets.UTF_8)));
        }

        private Component labelComponent(Attribute attribute) {
            String value = trimToEmpty(label);
            return value.isEmpty() ? Component.translatable(attribute.getDescriptionId()) : Component.literal(value);
        }

        private static double resolveValue(Double preferred, Double legacy, double fallback) {
            return sanitize(preferred != null ? preferred : legacy != null ? legacy : fallback);
        }
    }

    public record ConfiguredAttribute(ResourceLocation id,
                                      Attribute attribute,
                                      Component label,
                                      AttributeScale scale,
                                      UUID uuid) {
        private static ConfiguredAttribute of(ResourceLocation id, Attribute attribute, Component label, AttributeScale scale, UUID uuid) {
            return new ConfiguredAttribute(id, attribute, label, scale, uuid);
        }

        public double displayValue(int wrath) {
            return scale.value(wrath);
        }

        public AttributeModifier modifier(int wrath) {
            double amount = displayValue(wrath);
            if (scale.operation() != AttributeModifier.Operation.ADDITION) {
                amount /= 100.0D;
            }
            return new AttributeModifier(uuid, "Lovin " + id, amount, scale.operation());
        }

        public String format(double value) {
            return scale.format(value);
        }

        public String formatLimit() {
            return scale.formatLimit();
        }
    }

    private record ItemMatcher(Set<ResourceLocation> ids, Set<TagKey<Item>> tags) {
        private static ItemMatcher empty() {
            return new ItemMatcher(Set.of(), Set.of());
        }

        private static ItemMatcher parse(List<String> entries) {
            Set<ResourceLocation> ids = new HashSet<>();
            Set<TagKey<Item>> tags = new HashSet<>();
            for (String entry : entries) {
                ResourceLocation id = parseId(entry);
                if (id == null) {
                    continue;
                }
                if (isTagEntry(entry)) {
                    tags.add(TagKey.create(Registries.ITEM, id));
                } else {
                    ids.add(id);
                }
            }
            return new ItemMatcher(Set.copyOf(ids), Set.copyOf(tags));
        }

        private boolean matches(ItemStack stack) {
            if (!ids.isEmpty() && ids.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                return true;
            }
            if (!tags.isEmpty()) {
                for (TagKey<Item> tag : tags) {
                    if (stack.is(tag)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    static List<GrowthTarget> parseGrowthTargets(List<JsonElement> entries) {
        Map<String, GrowthTarget> targets = new LinkedHashMap<>();
        for (JsonElement entry : entries) {
            try {
                String target;
                int kills;
                int wrath;
                if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
                    String[] legacy = entry.getAsString().split("=", -1);
                    if (legacy.length > 2) {
                        throw new IllegalArgumentException("Invalid legacy target");
                    }
                    target = legacy[0].trim();
                    kills = 1;
                    wrath = legacy.length == 2 ? Integer.parseInt(legacy[1].trim()) : DEFAULT_TARGET_POINTS;
                } else {
                    JsonObject object = entry.getAsJsonObject();
                    target = object.get("id").getAsString().trim();
                    kills = Integer.parseInt(object.get("kills").getAsString());
                    wrath = Integer.parseInt(object.get("wrath").getAsString());
                }
                ResourceLocation id = parseId(target);
                if (id == null) {
                    throw new IllegalArgumentException("Invalid entity ID");
                }
                Milestone milestone = new Milestone(kills, wrath);
                GrowthTarget parsed = new GrowthTarget(id, isTagEntry(target), new ArrayList<>());
                GrowthTarget existing = targets.computeIfAbsent(parsed.key(), key -> parsed);
                if (existing.milestones().stream().anyMatch(value -> value.kills() == kills)) {
                    throw new IllegalArgumentException("Duplicate threshold for " + target);
                }
                existing.milestones().add(milestone);
            } catch (RuntimeException e) {
                LOGGER.warn("Ignoring invalid Lovin's Wrath milestone {}: {}", entry, e.getMessage());
            }
        }
        return targets.values().stream()
                .map(target -> new GrowthTarget(target.id(), target.tag(),
                        target.milestones().stream().sorted(java.util.Comparator.comparingInt(Milestone::kills)).toList()))
                .toList();
    }

    public static final class GrowthTarget {
        private final ResourceLocation id;
        private final boolean tag;
        private final List<Milestone> milestones;
        private final String key;
        private final TagKey<EntityType<?>> tagKey;

        public GrowthTarget(ResourceLocation id, boolean tag, List<Milestone> milestones) {
            this.id = id;
            this.tag = tag;
            this.milestones = milestones;
            this.key = tag ? ("#" + id) : id.toString();
            this.tagKey = tag ? TagKey.create(Registries.ENTITY_TYPE, id) : null;
        }

        public ResourceLocation id() {
            return id;
        }

        public boolean tag() {
            return tag;
        }

        public List<Milestone> milestones() {
            return milestones;
        }

        public String key() {
            return key;
        }

        public boolean matches(EntityType<?> type) {
            return tag ? type.is(tagKey) : id.equals(EntityType.getKey(type));
        }

        public Component label() {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            return tag || type == null ? Component.literal(key) : type.getDescription();
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof GrowthTarget other
                    && tag == other.tag
                    && java.util.Objects.equals(id, other.id)
                    && java.util.Objects.equals(milestones, other.milestones));
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, tag, milestones);
        }

        @Override
        public String toString() {
            return "GrowthTarget[id=" + id + ", tag=" + tag + ", milestones=" + milestones + "]";
        }
    }
}
