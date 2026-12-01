package com.kholodilin.repogrowth.badges.repository;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON ↔ typed {@link BadgeConfig} using String storage in JDBC. */
public final class BadgeConfigCodec {
  private final JsonMapper json;

  public BadgeConfigCodec(JsonMapper json) {
    this.json = json;
  }

  public String write(BadgeConfig config) {
    return write(config, null);
  }

  public String write(BadgeConfig config, String name) {
    Map<String, Object> map = toMap(config);
    if (name != null && !name.isBlank()) {
      map.put("name", name.trim());
    }
    return json.writeValueAsString(map);
  }

  public String readName(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    JsonNode node = json.readTree(raw);
    JsonNode value = node.get("name");
    if (value == null || value.isNull()) {
      return null;
    }
    String text = value.asString();
    return text == null || text.isBlank() ? null : text.trim();
  }

  public String writeKit(BadgeKitConfig config) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("includeCompactProfile", config.includeCompactProfile());
    map.put("includeRepositoryTraffic", config.includeRepositoryTraffic());
    map.put("includePortfolioGrowth", config.includePortfolioGrowth());
    map.put("includeTopRepositories", config.includeTopRepositories());
    map.put("showOwner", config.showOwner());
    return json.writeValueAsString(map);
  }

  public BadgeKitConfig readKit(String raw) {
    if (raw == null || raw.isBlank()) {
      return BadgeKitConfig.defaults();
    }
    JsonNode node = json.readTree(raw);
    return new BadgeKitConfig(
        bool(node, "includeCompactProfile", true),
        bool(node, "includeRepositoryTraffic", true),
        bool(node, "includePortfolioGrowth", true),
        bool(node, "includeTopRepositories", true),
        bool(node, "showOwner", true));
  }

  public BadgeConfig read(BadgeType type, String raw) {
    if (raw == null || raw.isBlank()) {
      return defaults(type);
    }
    JsonNode node = json.readTree(raw);
    return switch (type) {
      case PROFILE ->
          new ProfileBadgeConfig(
              format(node),
              metrics(node),
              bool(node, "showChange", true),
              bool(node, "showMiniCharts", true),
              bool(node, "includeProfileViews", false),
              bool(node, "showOwner", true));
      case REPOSITORY ->
          new RepositoryBadgeConfig(
              format(node),
              metrics(node),
              bool(node, "showChange", true),
              bool(node, "showMiniCharts", true),
              bool(node, "showOwner", true));
      case PORTFOLIO_GROWTH ->
          new PortfolioGrowthConfig(
              portfolioMode(node),
              bool(node, "showOwner", true),
              metricOr(node, "metric", BadgeMetric.STARS));
      case TOP_REPOSITORIES ->
          new TopRepositoriesConfig(
              intVal(node, "count", TopRepositoriesConfig.DEFAULT_COUNT),
              selectionMode(node),
              metricOr(node, "rankBy", BadgeMetric.STARS),
              longList(node, "repositoryIds"),
              bool(node, "showDescription", true),
              bool(node, "showLanguage", true),
              bool(node, "showMiniCharts", true),
              bool(node, "excludeArchived", true),
              bool(node, "excludeForks", true),
              bool(node, "showOwner", true),
              bool(node, "showPortfolioTotal", true),
              bool(node, "showComparisonBars", true));
      case VIEW_COUNTER -> new ViewCounterConfig(text(node, "label", "Profile views"));
    };
  }

  private static BadgeConfig defaults(BadgeType type) {
    return switch (type) {
      case PROFILE -> ProfileBadgeConfig.defaults();
      case REPOSITORY -> RepositoryBadgeConfig.defaults();
      case PORTFOLIO_GROWTH -> PortfolioGrowthConfig.defaults();
      case TOP_REPOSITORIES -> TopRepositoriesConfig.defaults();
      case VIEW_COUNTER -> ViewCounterConfig.defaults();
    };
  }

  private Map<String, Object> toMap(BadgeConfig config) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("type", config.type().name());
    switch (config) {
      case ProfileBadgeConfig c -> {
        map.put("format", c.format().name());
        map.put("metrics", c.metrics().stream().map(Enum::name).toList());
        map.put("showChange", c.showChange());
        map.put("showMiniCharts", c.showMiniCharts());
        map.put("includeProfileViews", c.includeProfileViews());
        map.put("showOwner", c.showOwner());
      }
      case RepositoryBadgeConfig c -> {
        map.put("format", c.format().name());
        map.put("metrics", c.metrics().stream().map(Enum::name).toList());
        map.put("showChange", c.showChange());
        map.put("showMiniCharts", c.showMiniCharts());
        map.put("showOwner", c.showOwner());
      }
      case PortfolioGrowthConfig c -> {
        map.put("mode", c.mode().name());
        map.put("showOwner", c.showOwner());
        map.put("metric", c.metric().name());
      }
      case TopRepositoriesConfig c -> {
        map.put("count", c.count());
        map.put("selectionMode", c.selectionMode().name());
        map.put("rankBy", c.rankBy().name());
        map.put("repositoryIds", c.repositoryIds());
        map.put("showDescription", c.showDescription());
        map.put("showLanguage", c.showLanguage());
        map.put("showMiniCharts", c.showMiniCharts());
        map.put("excludeArchived", c.excludeArchived());
        map.put("excludeForks", c.excludeForks());
        map.put("showOwner", c.showOwner());
        map.put("showPortfolioTotal", c.showPortfolioTotal());
        map.put("showComparisonBars", c.showComparisonBars());
      }
      case ViewCounterConfig c -> map.put("label", c.label());
    }
    return map;
  }

  private static BadgeFormat format(JsonNode node) {
    return BadgeFormat.parse(text(node, "format", BadgeFormat.DEFAULT.name()));
  }

  private static List<BadgeMetric> metrics(JsonNode node) {
    JsonNode arr = node.get("metrics");
    if (arr == null || !arr.isArray()) {
      return List.of();
    }
    List<BadgeMetric> out = new ArrayList<>();
    for (JsonNode item : arr) {
      out.add(BadgeMetric.parse(item.asString()));
    }
    return out;
  }

  private static PortfolioGrowthConfig.Mode portfolioMode(JsonNode node) {
    String raw = text(node, "mode", PortfolioGrowthConfig.Mode.TOTAL_STARS.name());
    try {
      return PortfolioGrowthConfig.Mode.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("Unsupported portfolio mode: " + raw);
    }
  }

  private static TopRepositoriesConfig.SelectionMode selectionMode(JsonNode node) {
    String raw = text(node, "selectionMode", TopRepositoriesConfig.SelectionMode.AUTOMATIC.name());
    try {
      return TopRepositoriesConfig.SelectionMode.valueOf(raw);
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("Unsupported selection mode: " + raw);
    }
  }

  private static BadgeMetric metricOr(JsonNode node, String field, BadgeMetric fallback) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return fallback;
    }
    return BadgeMetric.parse(value.asString());
  }

  private static List<Long> longList(JsonNode node, String field) {
    JsonNode arr = node.get(field);
    if (arr == null || !arr.isArray()) {
      return List.of();
    }
    List<Long> out = new ArrayList<>();
    for (JsonNode item : arr) {
      out.add(item.asLong());
    }
    return out;
  }

  private static boolean bool(JsonNode node, String field, boolean fallback) {
    JsonNode value = node.get(field);
    return value == null || value.isNull() ? fallback : value.asBoolean();
  }

  private static int intVal(JsonNode node, String field, int fallback) {
    JsonNode value = node.get(field);
    return value == null || value.isNull() ? fallback : value.asInt();
  }

  private static String text(JsonNode node, String field, String fallback) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return fallback;
    }
    String text = value.asString();
    return text == null || text.isBlank() ? fallback : text;
  }
}
