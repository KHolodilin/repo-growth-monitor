package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
/** Resolves the public landing URI for a published badge click. */
public class BadgeRedirectDestination {
  private final RepositoryService repositories;

  public URI resolve(BadgeRecord badge, String publicBase) {
    GitHubOwner owner = repositories.owner(badge.ownerId());
    if (!PublicRoutes.owner(owner.login())) {
      throw ApiException.notFound("Badge not found");
    }
    String period = badge.period().wire();
    return switch (badge.badgeType()) {
      case PROFILE, VIEW_COUNTER, TOP_REPOSITORIES, MOST_USED_LANGUAGES ->
          ownerPage(publicBase, owner.login());
      case PORTFOLIO_GROWTH ->
          URI.create(
              BadgeBrandLinks.ownerPage(publicBase, owner.login()) + "?tab=stats&period=" + period);
      case REPOSITORY -> repositoryDestination(badge, publicBase, owner.login());
    };
  }

  private URI repositoryDestination(BadgeRecord badge, String publicBase, String ownerLogin) {
    if (badge.repositoryId() == null) {
      return ownerPage(publicBase, ownerLogin);
    }
    Repository repo = repositories.get(badge.repositoryId());
    if (!PublicRoutes.repository(repo.name())) {
      throw ApiException.notFound("Badge not found");
    }
    return URI.create(BadgeBrandLinks.repositoryPage(publicBase, ownerLogin, repo.name()));
  }

  private static URI ownerPage(String publicBase, String ownerLogin) {
    return URI.create(BadgeBrandLinks.ownerPage(publicBase, ownerLogin));
  }
}
