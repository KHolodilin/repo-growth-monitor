package com.kholodilin.repogrowth.collection.model;

/** Catalog repository identity plus its owner login, as needed to route a collection request. */
public record RepositoryWithOwner(long id, long githubId, String name, String ownerLogin) {}
