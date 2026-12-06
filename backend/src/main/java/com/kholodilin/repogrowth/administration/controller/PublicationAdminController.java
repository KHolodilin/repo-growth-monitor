package com.kholodilin.repogrowth.administration.controller;

import com.kholodilin.repogrowth.administration.model.PublicationAdminView;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import com.kholodilin.repogrowth.administration.service.BadgePublicationImpactPort.BadgeConfirmation;
import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.AppHttpHeaders;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class PublicationAdminController {
  private final PublicationService policy;
  private final OperatorAccess operator;

  public PublicationAdminController(PublicationService policy, OperatorAccess operator) {
    this.policy = policy;
    this.operator = operator;
  }

  @GetMapping("/repositories/{id}/publication")
  public PublicationAdminView get(@PathVariable long id) {
    PublicationAdminView publication = policy.adminPublication(id);
    operator.requireOwnerAdmin(publication.ownerId());
    return publication;
  }

  public record ImpactRequest(PublicationPolicy configured, Long expectedRevision) {}

  @PostMapping("/repositories/{id}/publication/impact")
  public PublicationService.PublicationImpact impact(
      @PathVariable long id, @RequestBody ImpactRequest request) {
    PublicationAdminView current = get(id);
    requireExpectedRevision(request.expectedRevision());
    return policy.impact(id, current.ownerId(), request.configured(), request.expectedRevision());
  }

  public record SaveRequest(
      PublicationPolicy configured,
      Long expectedRevision,
      String impactFingerprint,
      List<BadgeConfirmation> confirmedBadges) {}

  @PostMapping("/repositories/{id}/publication")
  public PublicationService.PublicationApplyResult publish(
      @PathVariable long id,
      @RequestBody SaveRequest request,
      Authentication auth,
      @RequestHeader(value = AppHttpHeaders.REQUEST_ID, required = false) String requestId) {
    PublicationAdminView current = get(id);
    requireExpectedRevision(request.expectedRevision());
    return policy.apply(
        id,
        request.configured(),
        request.expectedRevision(),
        request.impactFingerprint(),
        request.confirmedBadges(),
        operator.userId(auth.getPrincipal()),
        current.ownerId(),
        requestId);
  }

  private static void requireExpectedRevision(Long revision) {
    if (revision == null) {
      throw ApiException.validation("expectedRevision is required");
    }
  }
}
