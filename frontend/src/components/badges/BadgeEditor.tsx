import {
  PROFILE_METRICS,
  REPOSITORY_METRICS,
  defaultNameForType,
  metricLimitForFormat,
  toggleMetric,
  usesDisplayOptions,
  usesKitOptions,
  usesMetrics,
  usesPeriod,
  usesPortfolioOptions,
  usesRepository,
  usesTopOptions,
} from "../../lib/badges/config";
import type { BadgeConfig } from "../../lib/badges/types";
import { DisplayOptions } from "./DisplayOptions";
import { MetricSelector } from "./MetricSelector";
import { PeriodSelector } from "./PeriodSelector";
import { PortfolioGrowthChartOptions } from "./PortfolioGrowthChartOptions";
import { ProfileKitOptions } from "./ProfileKitOptions";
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
  const periodCaption =
    config.type === "TOP_REPOSITORIES"
      ? `Used for traffic metrics. ${config.ranking === "STARS" ? "Stars" : config.ranking.charAt(0) + config.ranking.slice(1).toLowerCase().replaceAll("_", " ")} show the current total.`
      : null;
  const periodActive = usesPeriod(config);
  const showPeriodControl =
    config.type === "PORTFOLIO_GROWTH" ||
    config.type === "PROFILE_KIT" ||
    config.type === "TOP_REPOSITORIES" ||
    config.type === "PROFILE" ||
    config.type === "REPOSITORY";

  return (
    <div className="space-y-5">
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
        {nameTouched ? null : null}
      </div>

      <ThemeSelector theme={config.theme} onTheme={(theme) => patch({ ...config, theme })} />

      {usesRepository(config) && config.type === "REPOSITORY" && (
        <RepositorySelection
          repositories={repositories}
          selectedId={config.repositoryId}
          loading={repositoriesLoading}
          onSelect={(repositoryId) => patch({ ...config, repositoryId })}
        />
      )}

      {usesDisplayOptions(config) &&
        (config.type === "PROFILE" || config.type === "REPOSITORY") && (
          <DisplayOptions
            format={config.format}
            showChange={config.showChange}
            showMiniCharts={config.showMiniCharts}
            onFormat={(format) =>
              patch({
                ...config,
                format,
                showMiniCharts: format === "COMPACT" ? false : config.showMiniCharts,
              })
            }
            onShowChange={(showChange) => patch({ ...config, showChange })}
            onShowMiniCharts={(showMiniCharts) => patch({ ...config, showMiniCharts })}
          />
        )}

      {usesMetrics(config) && (config.type === "PROFILE" || config.type === "REPOSITORY") && (
        <MetricSelector
          available={config.type === "PROFILE" ? PROFILE_METRICS : REPOSITORY_METRICS}
          selected={config.metrics}
          format={config.format}
          limit={metricLimitForFormat(config.format)}
          onToggle={(metric) => {
            const limit = metricLimitForFormat(config.format);
            if (!config.metrics.includes(metric) && config.metrics.length >= limit) {
              return;
            }
            patch({ ...config, metrics: toggleMetric(config.metrics, metric) });
          }}
        />
      )}

      {showPeriodControl && (
        <PeriodSelector
          period={config.period}
          onPeriod={(period) => patch({ ...config, period })}
          disabled={
            !periodActive && config.type !== "PORTFOLIO_GROWTH" && config.type !== "PROFILE_KIT"
          }
          caption={
            config.type === "TOP_REPOSITORIES" && !periodActive
              ? periodCaption
              : config.type === "PORTFOLIO_GROWTH" && config.period === "all"
                ? "Tracked history"
                : periodCaption
          }
        />
      )}

      {usesPortfolioOptions(config) && config.type === "PORTFOLIO_GROWTH" && (
        <PortfolioGrowthChartOptions
          metric={config.metric}
          mode={config.mode}
          showOwner={config.showOwner}
          onMetric={(metric) => {
            const next = { ...config, metric };
            if (!nameTouched) {
              next.name = defaultNameForType("PORTFOLIO_GROWTH", metric);
            }
            patch(next);
          }}
          onMode={(mode) => patch({ ...config, mode })}
          onShowOwner={(showOwner) => patch({ ...config, showOwner })}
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

      {usesKitOptions(config) && config.type === "PROFILE_KIT" && (
        <ProfileKitOptions
          blocks={config.blocks}
          compactMetrics={config.compactMetrics}
          trafficMetrics={config.trafficMetrics}
          topCount={config.topCount}
          growthMode={config.growthMode}
          layout={config.layout}
          showOwner={config.showOwner}
          onBlocks={(blocks) => patch({ ...config, blocks })}
          onCompactMetrics={(compactMetrics) => patch({ ...config, compactMetrics })}
          onTrafficMetrics={(trafficMetrics) => patch({ ...config, trafficMetrics })}
          onTopCount={(topCount) => patch({ ...config, topCount })}
          onGrowthMode={(growthMode) => patch({ ...config, growthMode })}
          onLayout={(layout) => patch({ ...config, layout })}
          onShowOwner={(showOwner) => patch({ ...config, showOwner })}
        />
      )}

      {(config.type === "PROFILE" || config.type === "REPOSITORY") && (
        <ToggleRow
          label="Show owner"
          checked={config.showOwner}
          onChange={(showOwner) => patch({ ...config, showOwner })}
        />
      )}

      {config.type === "VIEW_COUNTER" && (
        <p className="text-sm text-muted-foreground">
          View counter tracks profile image loads. Theme changes do not reset the counter; preview
          and HEAD requests do not increment it.
        </p>
      )}
    </div>
  );
}
