package com.kholodilin.repogrowth.collection.model;

/** Catalog repository identity plus its owner login, as needed to route a collection request. */
public record RepositoryWithOwner(
    long id, long githubId, String name, String ownerLogin, String visibility) {
  /** Backward-compatible constructor when visibility is unknown. */
  public RepositoryWithOwner(long id, long githubId, String name, String ownerLogin) {
    this(id, githubId, name, ownerLogin, null);
  }

  public boolean knownPublic() {
    return visibility != null && "PUBLIC".equalsIgnoreCase(visibility.trim());
  }
}
