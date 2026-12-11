import {
  PROFILE_METRICS,
  REPOSITORY_METRICS,
  defaultNameForType,
  metricLimitForBadge,
  toggleMetric,
  usesDisplayOptions,
  usesLanguagesOptions,
  usesMetrics,
  usesPeriod,
  usesPortfolioOptions,
  usesRepository,
  usesTopOptions,
} from "../../lib/badges/config";
import type { BadgeConfig, BadgeMetric } from "../../lib/badges/types";
import { DisplayOptions } from "./DisplayOptions";
import { LanguagesOptions } from "./LanguagesOptions";
import { MetricSelector } from "./MetricSelector";
import { PeriodSelector } from "./PeriodSelector";
import { PortfolioGrowthChartOptions } from "./PortfolioGrowthChartOptions";
import { RepositorySelection, type RepoOption } from "./RepositorySelection";
import { ToggleRow } from "./segmented";
import { ThemeSelector } from "./ThemeSelector";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";

export function BadgeEditor({
  config,
  repositories,
  repositoriesLoading = false,
  nameTouched,
  onChange,
  onNameTouched,
}: {
  config: BadgeConfig;
  repositories: RepoOption[];
  repositoriesLoading?: boolean;
  nameTouched: boolean;
  onChange: (config: BadgeConfig) => void;
  onNameTouched: () => void;
}) {
  function patch<T extends BadgeConfig>(next: T) {
    onChange(next);
  }

  const nameInvalid = !config.name.trim() || config.name.trim().length > 80;
  const periodActive = usesPeriod(config);
  const showPeriodControl =
    config.type === "PORTFOLIO_GROWTH" ||
    config.type === "TOP_REPOSITORIES" ||
    config.type === "PROFILE" ||
    config.type === "REPOSITORY";
  const showDisplayToggles =
    usesDisplayOptions(config) &&
    (config.type === "PROFILE" || config.type === "REPOSITORY") &&
    config.format === "STATISTICS_CARD";
  const showOwnerToggle =
    config.type === "PROFILE" ||
    config.type === "REPOSITORY" ||
    config.type === "PORTFOLIO_GROWTH" ||
    config.type === "TOP_REPOSITORIES";

  return (
    <div className="space-y-5">
      {/* 1. Name */}
      <div className="space-y-2">
        <label className="text-sm font-medium text-foreground" htmlFor="badge-name">
          Name
        </label>
        <input
          id="badge-name"
          className="w-full rounded-md border bg-card px-3 py-2 text-sm"
          value={config.name}
          maxLength={80}
          onChange={(event) => {
            onNameTouched();
            patch({ ...config, name: event.target.value });
          }}
        />
        {nameInvalid && (
          <p role="alert" className="text-xs text-red-700">
            Enter a name (max 80 characters).
          </p>
        )}
      </div>

      {/* 2. Repository */}
      {usesRepository(config) && config.type === "REPOSITORY" && (
        <RepositorySelection
          repositories={repositories}
          selectedId={config.repositoryId}
          loading={repositoriesLoading}
          onSelect={(repositoryId) => patch({ ...config, repositoryId })}
        />
      )}

      {/* 3. Display / Chart mode */}
      {usesDisplayOptions(config) &&
        (config.type === "PROFILE" || config.type === "REPOSITORY") && (
          <DisplayOptions
            format={config.format}
            onFormat={(format) =>
              patch({
                ...config,
                format,
                showMiniCharts: format === "COMPACT" ? false : config.showMiniCharts,
              })
            }
          />
        )}
      {usesPortfolioOptions(config) && config.type === "PORTFOLIO_GROWTH" && (
        <PortfolioGrowthChartOptions
          mode={config.mode}
          onMode={(mode) => patch({ ...config, mode })}
        />
      )}

      {/* 4. Period */}
      {showPeriodControl && (
        <PeriodSelector
          period={config.period}
          onPeriod={(period) => patch({ ...config, period })}
          disabled={!periodActive && config.type !== "PORTFOLIO_GROWTH"}
        />
      )}

      {/* 5. Theme */}
      <ThemeSelector theme={config.theme} onTheme={(theme) => patch({ ...config, theme })} />

      {/* 6. Metrics (+ Top count / Repositories for Top) */}
      {usesMetrics(config) && (config.type === "PROFILE" || config.type === "REPOSITORY") && (
        <MetricSelector
          available={config.type === "PROFILE" ? PROFILE_METRICS : REPOSITORY_METRICS}
          selected={profileSelectedMetrics(config)}
          format={config.format}
          limit={metricLimitForBadge(config.format, config.type)}
          onToggle={(metric) => {
            const limit = metricLimitForBadge(config.format, config.type);
            const current = profileSelectedMetrics(config);
            if (!current.includes(metric) && current.length >= limit) {
              return;
            }
            const metrics = toggleMetric(current, metric);
            if (config.type === "PROFILE") {
              patch({
                ...config,
                metrics,
                includeProfileViews: metrics.includes("PROFILE_VIEWS"),
              });
              return;
            }
            patch({ ...config, metrics });
          }}
        />
      )}
      {usesPortfolioOptions(config) && config.type === "PORTFOLIO_GROWTH" && (
        <MetricSelector
          mode="single"
          label="Metric"
          value={config.metric}
          available={[...PROFILE_METRICS]}
          onChange={(metric) => {
            const next = { ...config, metric };
            if (!nameTouched) {
              next.name = defaultNameForType("PORTFOLIO_GROWTH", metric);
            }
            patch(next);
          }}
        />
      )}
      {usesTopOptions(config) && config.type === "TOP_REPOSITORIES" && (
        <TopRepositoriesOptions
          count={config.count}
          ranking={config.ranking}
          selection={config.selection}
          repositoryIds={config.repositoryIds}
          repositories={repositories}
          excludeArchived={config.excludeArchived}
          excludeForks={config.excludeForks}
          showPortfolioTotal={config.showPortfolioTotal}
          showComparisonBars={config.showComparisonBars}
          showOwner={config.showOwner}
          onCount={(count) => patch({ ...config, count })}
          onRanking={(ranking) => {
            const next = { ...config, ranking };
            if (!nameTouched) {
              const label =
                ranking === "STARS"
                  ? "Top repositories by stars"
                  : `Top repositories by ${ranking.toLowerCase().replaceAll("_", " ")}`;
              next.name = label;
            }
            patch(next);
          }}
          onSelection={(selection) => patch({ ...config, selection })}
          onRepositoryIds={(repositoryIds) => patch({ ...config, repositoryIds })}
          onExcludeArchived={(excludeArchived) => patch({ ...config, excludeArchived })}
          onExcludeForks={(excludeForks) => patch({ ...config, excludeForks })}
          onShowPortfolioTotal={(showPortfolioTotal) => patch({ ...config, showPortfolioTotal })}
          onShowComparisonBars={(showComparisonBars) => patch({ ...config, showComparisonBars })}
          onShowOwner={(showOwner) => patch({ ...config, showOwner })}
        />
      )}

      {usesLanguagesOptions(config) && config.type === "MOST_USED_LANGUAGES" && (
        <LanguagesOptions
          count={config.count}
          showOwner={config.showOwner}
          onCount={(count) => patch({ ...config, count })}
          onShowOwner={(showOwner) => patch({ ...config, showOwner })}
        />
      )}

      {/* 9–10. Show change / Mini charts (Profile + Repository statistics card) */}
      {usesDisplayOptions(config) &&
        (config.type === "PROFILE" || config.type === "REPOSITORY") && (
          <>
            <ToggleRow
              label="Show change"
              checked={config.showChange}
              onChange={(showChange) => patch({ ...config, showChange })}
            />
            {showDisplayToggles && (
              <ToggleRow
                label="Mini charts"
                checked={config.showMiniCharts}
                onChange={(showMiniCharts) => patch({ ...config, showMiniCharts })}
              />
            )}
          </>
        )}

      {/* 15. Show owner (Top owns its toggle inside TopRepositoriesOptions) */}
      {showOwnerToggle &&
        config.type !== "TOP_REPOSITORIES" &&
        (config.type === "PROFILE" ||
          config.type === "REPOSITORY" ||
          config.type === "PORTFOLIO_GROWTH") && (
          <ToggleRow
            label="Show owner"
            checked={config.showOwner}
            onChange={(showOwner) => patch({ ...config, showOwner })}
          />
        )}
    </div>
  );
}

/** Surface legacy includeProfileViews as a selected PROFILE_VIEWS pill. */
function profileSelectedMetrics(config: BadgeConfig): BadgeMetric[] {
  if (config.type !== "PROFILE") {
    return config.type === "REPOSITORY" ? config.metrics : [];
  }
  if (config.includeProfileViews && !config.metrics.includes("PROFILE_VIEWS")) {
    return [...config.metrics, "PROFILE_VIEWS"];
  }
  return config.metrics;
}
