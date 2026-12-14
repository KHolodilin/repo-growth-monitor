package com.kholodilin.repogrowth.administration.model;

import java.time.Instant;
import java.util.List;

/** Typed administration projection for a repository's saved and effective publication policy. */
public record PublicationAdminView(
    long repositoryId,
    long ownerId,
    String canonicalPath,
    long revision,
    PublicationPolicy configured,
    PublicationPolicy effective,
    String visibility,
    Instant visibilityVerifiedAt,
    boolean publishable,
    List<BlockReason> blockReasons,
    List<AllowedAction> allowedActions) {

  public PublicationAdminView {
    blockReasons = blockReasons == null ? List.of() : List.copyOf(blockReasons);
    allowedActions = allowedActions == null ? List.of() : List.copyOf(allowedActions);
  }

  public enum BlockReason {
    RESERVED_PUBLIC_NAMESPACE,
    VISIBILITY_NOT_PUBLIC,
    VISIBILITY_NOT_VERIFIED,
    VISIBILITY_VERIFICATION_EXPIRED,
    VISIBILITY_VERIFICATION_IN_FUTURE
  }

  public enum AllowedAction {
    PREVIEW_IMPACT,
    UPDATE
  }
}
