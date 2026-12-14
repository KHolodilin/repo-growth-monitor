package com.kholodilin.repogrowth.identity.model;

/** Owner that a user may administer (GitHub access and related owner-scoped actions). */
public record OwnerAdminAssignment(
    long ownerId, long githubId, String login, String ownerType, boolean canManageGitHubAccess) {}
