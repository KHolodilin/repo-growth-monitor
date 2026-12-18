package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.SharedPublicPage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Collector claim/complete API for one shared public search or topic page. */
@RequiredArgsConstructor
@RestController
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
@RequestMapping("/internal/v1/public-pages")
public class SharedPublicPageController {
  private final SharedPublicPage pages;

  @PostMapping("/claim")
  public SharedPublicPage.Claim claim(@RequestBody KeyBody body, Authentication auth) {
    return pages.claim(auth.getName(), body.key());
  }

  @PostMapping("/complete")
  public ResponseEntity<Void> complete(@RequestBody Store body, Authentication auth) {
    return pages.complete(auth.getName(), body.key(), body.page())
        ? ResponseEntity.noContent().build()
        : ResponseEntity.status(409).build();
  }

  @PostMapping("/release")
  public ResponseEntity<Void> release(@RequestBody KeyBody body, Authentication auth) {
    pages.release(auth.getName(), body.key());
    return ResponseEntity.noContent().build();
  }

  public record KeyBody(String key) {}

  public record Store(String key, String page) {}
}
