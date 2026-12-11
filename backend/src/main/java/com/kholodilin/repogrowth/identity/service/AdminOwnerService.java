package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.catalog.service.TrackedOwnerLookup;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Resolves the single GitHub owner login this install's admin manages. Mock stacks set {@code
 * rgm.mock.admin-owner}; otherwise the most-tracked owner among tracked repositories is used.
 */
@RequiredArgsConstructor
@Service
public class AdminOwnerService {

  private final TrackedOwnerLookup trackedOwners;

  @Value("${rgm.mock.admin-owner:}")
  private final String mockAdminOwner;

  private String normalizedMockAdminOwner() {
    return mockAdminOwner == null ? "" : mockAdminOwner.trim();
  }

  public Optional<String> ownerLogin() {
    if (!normalizedMockAdminOwner().isEmpty()) {
      return Optional.of(normalizedMockAdminOwner());
    }
    return trackedOwners.mostTrackedOwnerLogin();
  }

  public String adminRepositoriesPath() {
    return ownerLogin()
        .map(login -> "/admin/owners/" + login + "/repositories")
        .orElse("/admin/repositories");
  }
}
