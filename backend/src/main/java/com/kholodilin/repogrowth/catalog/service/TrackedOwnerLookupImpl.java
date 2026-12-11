package com.kholodilin.repogrowth.catalog.service;

import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Resolves the most-tracked owner login from catalog persistence. */
@RequiredArgsConstructor
@Service
public class TrackedOwnerLookupImpl implements TrackedOwnerLookup {
  private final GitHubOwnerJdbcRepository owners;

  @Override
  public Optional<String> mostTrackedOwnerLogin() {
    return owners.findMostTrackedOwnerLogin();
  }
}
