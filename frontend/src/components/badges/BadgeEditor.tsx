import {
  PROFILE_METRICS,
  REPOSITORY_METRICS,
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
import { ThemeSelector } from "./ThemeSelector";
import { TopRepositoriesOptions } from "./TopRepositoriesOptions";

export function BadgeEditor({
  config,
  repositories,
  repositoriesLoading = false,
  onChange,
}: {
  config: BadgeConfig;
  repositories: RepoOption[];
  repositoriesLoading?: boolean;
  onChange: (config: BadgeConfig) => void;
}) {
  function patch<T extends BadgeConfig>(next: T) {
    onChange(next);
  }

  return (
    <div className="space-y-5">
      <ThemeSelector theme={config.theme} onTheme={(theme) => patch({ ...config, theme })} />

      {usesPeriod(config) && (
        <PeriodSelector
          period={config.period}
          onPeriod={(period) => patch({ ...config, period })}
        />
      )}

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
            includeProfileViews={config.type === "PROFILE" ? config.includeProfileViews : undefined}
            allowProfileViews={config.type === "PROFILE"}
            onFormat={(format) =>
              patch({
                ...config,
                format,
                showMiniCharts: format === "COMPACT" ? false : config.showMiniCharts,
              })
            }
            onShowChange={(showChange) => patch({ ...config, showChange })}
            onShowMiniCharts={(showMiniCharts) => patch({ ...config, showMiniCharts })}
            onIncludeProfileViews={
              config.type === "PROFILE"
                ? (includeProfileViews) => patch({ ...config, includeProfileViews })
                : undefined
            }
          />
        )}

      {usesMetrics(config) && (config.type === "PROFILE" || config.type === "REPOSITORY") && (
        <MetricSelector
          available={config.type === "PROFILE" ? PROFILE_METRICS : REPOSITORY_METRICS}
          selected={config.metrics}
          format={config.format}
          onToggle={(metric) => patch({ ...config, metrics: toggleMetric(config.metrics, metric) })}
        />
      )}

      {usesPortfolioOptions(config) && config.type === "PORTFOLIO_GROWTH" && (
        <PortfolioGrowthChartOptions
          mode={config.mode}
          onMode={(mode) => patch({ ...config, mode })}
        />
      )}

      {usesTopOptions(config) && config.type === "TOP_REPOSITORIES" && (
        <TopRepositoriesOptions
          count={config.count}
          ranking={config.ranking}
          selection={config.selection}
          repositoryIds={config.repositoryIds}
          repositories={repositories}
          showDescription={config.showDescription}
          showLanguage={config.showLanguage}
          excludeArchived={config.excludeArchived}
          excludeForks={config.excludeForks}
          showMiniCharts={config.showMiniCharts}
          exportLayout={config.exportLayout}
          onCount={(count) => patch({ ...config, count })}
          onRanking={(ranking) => patch({ ...config, ranking })}
          onSelection={(selection) => patch({ ...config, selection })}
          onRepositoryIds={(repositoryIds) => patch({ ...config, repositoryIds })}
          onShowDescription={(showDescription) => patch({ ...config, showDescription })}
          onShowLanguage={(showLanguage) => patch({ ...config, showLanguage })}
          onExcludeArchived={(excludeArchived) => patch({ ...config, excludeArchived })}
          onExcludeForks={(excludeForks) => patch({ ...config, excludeForks })}
          onShowMiniCharts={(showMiniCharts) => patch({ ...config, showMiniCharts })}
          onExportLayout={(exportLayout) => patch({ ...config, exportLayout })}
        />
      )}

      {usesKitOptions(config) && config.type === "PROFILE_KIT" && (
        <ProfileKitOptions
          blocks={config.blocks}
          compactMetrics={config.compactMetrics}
          trafficMetrics={config.trafficMetrics}
          topCount={config.topCount}
          growthMode={config.growthMode}
          onBlocks={(blocks) => patch({ ...config, blocks })}
          onCompactMetrics={(compactMetrics) => patch({ ...config, compactMetrics })}
          onTrafficMetrics={(trafficMetrics) => patch({ ...config, trafficMetrics })}
          onTopCount={(topCount) => patch({ ...config, topCount })}
          onGrowthMode={(growthMode) => patch({ ...config, growthMode })}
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
