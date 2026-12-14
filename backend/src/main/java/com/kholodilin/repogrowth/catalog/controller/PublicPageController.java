package com.kholodilin.repogrowth.catalog.controller;

import com.kholodilin.repogrowth.catalog.service.PublicHtmlService;
import com.kholodilin.repogrowth.catalog.util.PublicPageSuffix;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.PublicRoutes;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** Resolve publication before returning HTML. Unknown and unpublished paths are real 404s. */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Controller
public class PublicPageController {
  // Exclude reserved first segments at handler selection, before a generic entity route can shadow
  // SPA shells (/me/**, /admin/**) and static resources.
  private static final String OWNER =
      "/{owner:(?!(?i:api|admin|me|login|logout|oauth2|settings|assets|actuator|dashboard|repositories|search-runs|error|v3|swagger-ui.*)$)[A-Za-z0-9][A-Za-z0-9-]{0,99}}";
  private static final String REPO = OWNER + "/{repository}";
  private final PublicHtmlService pages;
  private Resource index = new ClassPathResource("static/index.html");

  /** Test seam: override the SPA index resource. */
  PublicPageController(PublicHtmlService pages, Resource index) {
    this.pages = pages;
    this.index = index;
  }

  @GetMapping(
      value = {
        OWNER,
        REPO,
        REPO + "/traffic/history",
        REPO + "/search-queries/{queryId}",
        REPO + "/search-queries/{queryId}/competitors/{githubId}",
        REPO + "/topics/{topic}",
        REPO + "/topics/{topic}/competitors/{githubId}"
      },
      produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<Resource> page(
      @PathVariable String owner,
      @PathVariable(required = false) String repository,
      @PathVariable(required = false) Long queryId,
      @PathVariable(required = false) String topic,
      @PathVariable(required = false) Long githubId,
      @RequestParam(required = false) String kind,
      HttpServletRequest request) {
    if (!PublicRoutes.owner(owner) || repository != null && !PublicRoutes.repository(repository))
      return ResponseEntity.notFound().build();
    try {
      var target = pages.resolve("/" + owner + (repository == null ? "" : "/" + repository));
      String suffix =
          PublicPageSuffix.resolve(
              pages,
              owner,
              repository,
              queryId,
              topic,
              githubId,
              request.getRequestURI(),
              target.canonicalPath());
      if (target.redirect()) {
        String query = request.getQueryString();
        return ResponseEntity.status(HttpStatus.PERMANENT_REDIRECT)
            .location(
                URI.create(target.canonicalPath() + suffix + (query == null ? "" : "?" + query)))
            .cacheControl(CacheControl.noStore())
            .build();
      }
      return index.exists()
          ? ResponseEntity.ok()
              .cacheControl(CacheControl.noStore())
              .contentType(MediaType.TEXT_HTML)
              .body(index)
          : ResponseEntity.notFound().build();
    } catch (ApiException e) {
      return ResponseEntity.notFound().build();
    }
  }
}
