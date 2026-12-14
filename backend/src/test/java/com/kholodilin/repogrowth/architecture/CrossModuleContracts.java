package com.kholodilin.repogrowth.architecture;

import static com.kholodilin.repogrowth.architecture.ModulePackages.ROOT;

import com.tngtech.archunit.core.domain.JavaClass;
import java.util.ArrayList;
import java.util.List;

/**
 * Explicit allowlist of dependencies from one functional business module to another module's
 * service/model/security/configuration types. Foreign repositories, controllers and integration
 * adapters are banned by dedicated rules and must never appear here.
 *
 * <p>The intended module DAG (bottom-up): {@code catalog} ← {@code administration} ← {@code
 * identity}; {@code events}, {@code stats}, {@code traffic}, {@code search} → catalog; {@code
 * topics} → catalog + narrow search model/math; read-side controllers → identity security +
 * administration publication gate; {@code collection} orchestrates every subject module via its
 * apply/sync services; {@code portfolio}/{@code badges} compose read modules and may reuse
 * collection idempotency. {@code catalog} depends on no other business module.
 *
 * <p>{@link Contract#targetType()} is either the fully-qualified name of a top-level type (nested
 * types resolve to their outermost class) or a package pattern ending in {@code ..}.
 */
public final class CrossModuleContracts {
  /** One permitted edge: source module may depend on target type(s) in the target module. */
  public record Contract(
      String sourceModule, String targetModule, String targetType, String reason) {
    public boolean isPackagePattern() {
      return targetType.endsWith("..");
    }

    public boolean matches(String source, JavaClass target) {
      if (!sourceModule.equals(source)) {
        return false;
      }
      JavaClass top = outermost(target);
      if (isPackagePattern()) {
        String pkg = targetType.substring(0, targetType.length() - 2);
        String targetPackage = top.getPackageName();
        return targetPackage.equals(pkg) || targetPackage.startsWith(pkg + ".");
      }
      return top.getName().equals(targetType);
    }
  }

  public static final List<Contract> ALLOWED = build();

  private CrossModuleContracts() {}

  public static boolean permits(String sourceModule, JavaClass target) {
    for (Contract contract : ALLOWED) {
      if (contract.matches(sourceModule, target)) {
        return true;
      }
    }
    return false;
  }

  static JavaClass outermost(JavaClass javaClass) {
    JavaClass current = javaClass;
    while (current.getEnclosingClass().isPresent()) {
      current = current.getEnclosingClass().get();
    }
    return current;
  }

  private static List<Contract> build() {
    List<Contract> out = new ArrayList<>();
    String publicationGate = "service.PublicationService";

    allow(
        out,
        "administration",
        "catalog",
        "publication and admin repository views read catalog rows; publication implements the"
            + " catalog publication port",
        "model..",
        "service.PublicationAccess",
        "service.RepositoryService",
        "service.CatalogSnapshotApply",
        "service.ActivityClassifier",
        "service.RepositoryHealthService",
        "model.RepositoryHealthResponse");

    allow(
        out,
        "identity",
        "administration",
        "access policy and published-read filter consult the publication gate; identity"
            + " implements the administration operator port",
        publicationGate,
        "service.OperatorAccess");
    allow(
        out,
        "identity",
        "catalog",
        "identity adapts catalog resource-access and publication ports and reads the"
            + " most-tracked owner through the catalog lookup port",
        "service.CatalogResourceAccess",
        "service.PublicationAccess",
        "service.TrackedOwnerLookup");

    for (String readModule : List.of("events", "stats", "traffic")) {
      allow(
          out,
          readModule,
          "catalog",
          readModule + " reads are keyed by catalog repositories",
          "model..",
          "service.RepositoryService");
    }
    allow(
        out,
        "search",
        "catalog",
        "search enriches results with catalog repositories and competitor cards",
        "model..",
        "service.RepositoryService",
        "service.CatalogSnapshotApply",
        "service.ActivityClassifier",
        "model.CompetitorCard",
        "service.CompetitorCardAssembler");
    allow(
        out,
        "topics",
        "catalog",
        "topic watches sync catalog repositories and assemble competitor cards",
        "model..",
        "service.RepositoryService",
        "service.CatalogSnapshotApply",
        "model.CompetitorCard",
        "service.CompetitorCardAssembler");
    allow(
        out,
        "portfolio",
        "catalog",
        "portfolio composes catalog repositories and health",
        "model..",
        "service.RepositoryService",
        "service.RepositoryHealthService",
        "service.ActivityClassifier",
        "service.PublicationAccess",
        "service.CatalogResourceAccess");
    allow(
        out,
        "portfolio",
        "traffic",
        "portfolio composes traffic KPIs and notices",
        "model..",
        "service.TrafficReadService",
        "service.AdminTrafficService",
        "util.TrafficCompleteness");
    allow(
        out,
        "portfolio",
        "stats",
        "portfolio composes stats series",
        "model..",
        "service.StatsReadService");
    allow(
        out,
        "portfolio",
        "collection",
        "portfolio merges collection progress and traffic probes; personal cabinet enqueues"
            + " credential-scoped collect/discover",
        "model..",
        "service.AdminCollectionProgress",
        "service.CollectionTrafficProbe",
        "service.CollectionRequestService");
    allow(
        out,
        "portfolio",
        "credentials",
        "personal cabinet lists memberships and scopes refresh to user PATs",
        "service.UserMembershipService",
        "model.UserCredentialMetadata",
        "model.UserRepositoryMembership");
    allow(
        out,
        "portfolio",
        "search",
        "portfolio highlights use successful search ranks",
        "model..",
        "service.SearchQueryService");
    allow(
        out,
        "portfolio",
        "events",
        "portfolio highlights use promotion events",
        "model..",
        "service.GrowthEventService");
    allow(
        out,
        "portfolio",
        "administration",
        "portfolio honours the publication gate",
        publicationGate);
    allow(
        out,
        "portfolio",
        "identity",
        "portfolio controllers authorize through identity security; personal cabinet uses"
            + " AppUser for ownership checks",
        "security..",
        "model.AppUser");

    for (String readModule : List.of("events", "search", "stats", "topics", "traffic")) {
      allow(
          out,
          readModule,
          "identity",
          readModule + " controllers authorize through identity security",
          "security..");
      allow(
          out,
          readModule,
          "administration",
          readModule + " public reads honour the publication gate",
          publicationGate);
    }

    allow(
        out,
        "collection",
        "catalog",
        "collection applies catalog snapshots and plans per repository",
        "model..",
        "service.CatalogSnapshotApply",
        "service.DiscoveredRepositoryCatalog",
        "service.RepositoryService",
        "service.RepositoryTrackingCommands");
    allow(
        out,
        "collection",
        "search",
        "collection plans search queries, applies search ranks and cancels deleted queries",
        "model..",
        "service.SearchCancellation",
        "service.SearchCollectionSupport",
        "service.SearchRankApply",
        "service.SearchQueryService");
    allow(
        out,
        "collection",
        "topics",
        "collection syncs topic watches and applies topic ranks",
        "model..",
        "service.TopicWatchSync",
        "service.TopicRankApply",
        "service.TopicVisibilityService");
    allow(
        out,
        "collection",
        "stats",
        "collection applies stats and language snapshots",
        "service.StatsSnapshotApply",
        "service.LanguageSnapshotApply");
    allow(
        out,
        "collection",
        "traffic",
        "collection applies traffic snapshots",
        "service.TrafficSnapshotApply");
    allow(
        out,
        "collection",
        "events",
        "collection applies growth events and their settings",
        "model..",
        "service.GrowthEventApply");
    allow(
        out,
        "collection",
        "administration",
        "collection honours the publication gate and refreshes publication metadata through"
            + " the metadata port",
        publicationGate,
        "service.RepositoryMetadataPublication");
    allow(
        out,
        "collection",
        "credentials",
        "collection leases GitHub credentials, schedules owner/user access checks, applies check"
            + " results, and writes user membership on discover",
        "service.CredentialVault",
        "service.CredentialPresence",
        "service.OwnerGitHubAccessService",
        "service.UserGitHubAccessService",
        "service.AccessCheckJobScheduler",
        "service.CollectionWorkCanceller",
        "service.DiscoveredRepositoryCredentials",
        "model.AccessCheckSchedulingUnavailable");
    allow(
        out,
        "collection",
        "identity",
        "collection requests are scoped to accounts and authorized through identity security;"
            + " refresh discovery is limited to assigned owners",
        "model.AppUser",
        "model.OwnerAdminAssignment",
        "service.UserAccountService",
        "service.OwnerAdminService",
        "security..");
    allow(
        out,
        "credentials",
        "identity",
        "owner/user GitHub access authorizes through identity, seeds mock owner-admin"
            + " assignments, and implements personal-cabinet tip signals for /me",
        "model.AppUser",
        "model.OwnerAdminAssignment",
        "security.OwnerAccessPolicy",
        "service.OwnerAdminService",
        "service.MockUserCatalog",
        "service.UserAccountService",
        "service.PersonalCabinetSignals");
    allow(
        out,
        "badges",
        "catalog",
        "badges resolve owners/repositories and validate scope against catalog",
        "model..",
        "service.RepositoryService");
    allow(
        out,
        "badges",
        "administration",
        "public badge projections honour the publication gate before aggregate/rank",
        publicationGate);
    allow(
        out,
        "badges",
        "stats",
        "badges compose stats KPIs, tip history and language snapshots for cards/charts",
        "model..",
        "service.StatsReadService",
        "service.LanguageSnapshotReadService",
        "model.StatsKpiResponse");
    allow(
        out,
        "badges",
        "traffic",
        "badges compose traffic KPIs and period totals for cards/top ranking",
        "model..",
        "service.TrafficReadService",
        "model.TrafficKpiResponse");
    allow(
        out,
        "badges",
        "identity",
        "badges admin controllers authorize through identity security",
        "security..");
    return List.copyOf(out);
  }

  private static void allow(
      List<Contract> out,
      String sourceModule,
      String targetModule,
      String reason,
      String... relativeTargets) {
    for (String relative : relativeTargets) {
      out.add(
          new Contract(
              sourceModule, targetModule, ROOT + "." + targetModule + "." + relative, reason));
    }
  }
}
