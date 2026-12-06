package com.kholodilin.repogrowth.badges.controller;

import com.kholodilin.repogrowth.badges.service.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@RestController
public class GoRedirectController {
  private final BadgeRedirectService redirects;

  public GoRedirectController(BadgeRedirectService redirects) {
    this.redirects = redirects;
  }

  @RequestMapping(
      value = "/go/{publicId}",
      method = {RequestMethod.GET, RequestMethod.HEAD})
  public ResponseEntity<Void> go(@PathVariable String publicId) {
    boolean track = isGet();
    URI destination = redirects.redirect(publicId, track);
    return ResponseEntity.status(HttpStatus.FOUND).location(destination).build();
  }

  @ExceptionHandler(BadgeRateLimitedException.class)
  public ResponseEntity<Void> rateLimited(BadgeRateLimitedException ex) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
        .build();
  }

  private static boolean isGet() {
    var attrs = RequestContextHolder.getRequestAttributes();
    if (attrs instanceof ServletRequestAttributes servletAttrs) {
      return "GET".equalsIgnoreCase(servletAttrs.getRequest().getMethod());
    }
    return true;
  }
}
