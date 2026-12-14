package com.kholodilin.repogrowth.catalog.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.CommunityFilesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReadmeObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SocialPreviewObservation;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositoryHealthFacts;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CatalogHealthFactsApplyTest {
  private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
  private static final RepositoryHealthFacts PREVIOUS =
      new RepositoryHealthFacts(
          "https://old.example", true, true, true, true, true, true, true, true, true, true);

  @Test
  void fallsBackToPreviousFactsWhenCommunityAndPreviewAreMissing() {
    Snapshot snapshot =
        snapshot(
            observation(null, null),
            null,
            null,
            new SocialPreviewObservation(null, "https://og"),
            false,
            false);
    RepositoryHealthFacts facts =
        CatalogHealthFactsApply.compute(repository("demo"), snapshot, PREVIOUS);
    assertThat(facts.homepage()).isNull();
    assertThat(facts.hasReadme()).isFalse();
    assertThat(facts.hasCodeOfConduct()).isTrue();
    assertThat(facts.hasContributing()).isTrue();
    assertThat(facts.hasSecurityPolicy()).isTrue();
    assertThat(facts.hasPullRequestTemplate()).isTrue();
    assertThat(facts.hasSocialPreview()).isTrue();
  }

  @Test
  void usesCommunityFlagsReadmeTextAndCustomPreview() {
    Snapshot snapshot =
        snapshot(
            observation(" https://demo.example ", "MIT"),
            new ReadmeObservation("README.md", "sha", "# Demo\nhello demo"),
            new CommunityFilesObservation(true, false, false, true, true, false),
            new SocialPreviewObservation(false, null),
            true,
            true);
    RepositoryHealthFacts facts =
        CatalogHealthFactsApply.compute(repository("demo"), snapshot, PREVIOUS);
    assertThat(facts.homepage()).isEqualTo("https://demo.example");
    assertThat(facts.hasReadme()).isTrue();
    assertThat(facts.readmeHasH1()).isTrue();
    assertThat(facts.readmeHasName()).isTrue();
    assertThat(facts.hasLicense()).isTrue();
    assertThat(facts.hasCodeOfConduct()).isFalse();
    assertThat(facts.hasContributing()).isTrue();
    assertThat(facts.hasSecurityPolicy()).isTrue();
    assertThat(facts.hasIssueTemplate()).isTrue();
    assertThat(facts.hasPullRequestTemplate()).isFalse();
    assertThat(facts.hasSocialPreview()).isFalse();
  }

  @Test
  void treatsReadmePresenceFromTextAloneAndLicenseFromRemote() {
    Snapshot snapshot =
        snapshot(
            observation("  ", "Apache-2.0"),
            new ReadmeObservation("README.md", "sha", "no heading"),
            CommunityFilesObservation.empty(),
            null,
            false,
            false);
    RepositoryHealthFacts facts =
        CatalogHealthFactsApply.compute(
            repository("demo"), snapshot, RepositoryHealthFacts.empty());
    assertThat(facts.homepage()).isNull();
    assertThat(facts.hasReadme()).isTrue();
    assertThat(facts.hasLicense()).isTrue();
    assertThat(facts.hasSocialPreview()).isFalse();
  }

  private static Snapshot snapshot(
      RepositoryObservation remote,
      ReadmeObservation readme,
      CommunityFilesObservation community,
      SocialPreviewObservation preview,
      boolean security,
      boolean issueTemplate) {
    return new Snapshot(
        NOW,
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        remote,
        List.of(),
        readme,
        community,
        null,
        null,
        false,
        security,
        issueTemplate,
        preview,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        true,
        0,
        List.of(),
        null,
        null);
  }

  private static RepositoryObservation observation(String homepage, String license) {
    return new RepositoryObservation(
        "99",
        "demo",
        "acme/demo",
        "d",
        false,
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        10L,
        2L,
        1L,
        0L,
        "https://github.com/acme/demo",
        Instant.parse("2026-01-01T00:00:00Z"),
        NOW,
        NOW,
        null,
        List.of(),
        homepage,
        license);
  }

  private static Repository repository(String name) {
    return new Repository(
        1L,
        99L,
        2L,
        name,
        "acme/" + name,
        "desc",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        1,
        1,
        1,
        0,
        1,
        true,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
