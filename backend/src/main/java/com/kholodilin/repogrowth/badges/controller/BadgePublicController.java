package com.kholodilin.repogrowth.badges.controller;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeImageService;
import com.kholodilin.repogrowth.badges.service.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import com.kholodilin.repogrowth.badges.service.BadgeWidgetService;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/badges")
public class BadgePublicController {
  private final BadgeImageService images;
  private final BadgeWidgetService widgets;
  private final BadgeRedirectService redirects;
  private final BadgeConfigValidator validator;

  public BadgePublicController(
      BadgeImageService images,
      BadgeWidgetService widgets,
      BadgeRedirectService redirects,
      BadgeConfigValidator validator) {
    this.images = images;
    this.widgets = widgets;
    this.redirects = redirects;
    this.validator = validator;
  }

  @RequestMapping(
      value = "/{publicId}/image.svg",
      method = {RequestMethod.GET, RequestMethod.HEAD})
  public ResponseEntity<String> image(
      @PathVariable String publicId,
      @RequestParam(required = false) String theme,
      @RequestParam(required = false) String period,
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
      @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
    BadgeTheme themeValue = theme == null ? null : validator.requireTheme(theme);
    Period periodValue = period == null ? null : validator.requirePeriod(period);
    boolean trackLoad = isGet() && !isBot(userAgent);
    BadgeImageService.ImageResult result =
        images.image(publicId, themeValue, periodValue, trackLoad && isGet());
    if (ifNoneMatch != null && ifNoneMatch.equals(result.etag())) {
      return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(result.etag()).build();
    }
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("image/svg+xml"))
        .eTag(result.etag())
        .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofMinutes(5)))
        .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
        .body(isGet() ? result.svg() : null);
  }

  @RequestMapping(
      value = "/{publicId}/widget.html",
      method = {RequestMethod.GET, RequestMethod.HEAD})
  public ResponseEntity<String> widget(
      @PathVariable String publicId,
      @RequestParam(required = false) String theme,
      @RequestParam(required = false) String period,
      @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch,
      @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
    BadgeTheme themeValue = theme == null ? null : validator.requireTheme(theme);
    Period periodValue = period == null ? null : validator.requirePeriod(period);
    boolean trackLoad = isGet() && !isBot(userAgent);
    BadgeWidgetService.WidgetResult result =
        widgets.widget(publicId, themeValue, periodValue, trackLoad && isGet());
    if (ifNoneMatch != null && ifNoneMatch.equals(result.etag())) {
      return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(result.etag()).build();
    }
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .eTag(result.etag())
        .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofMinutes(5)))
        .header(
            "Content-Security-Policy",
            "frame-ancestors *; default-src 'none'; style-src 'unsafe-inline'; img-src data:; font-src 'none'")
        .body(isGet() ? result.html() : null);
  }

  @RequestMapping(
      value = "/{publicId}/redirect",
      method = {RequestMethod.GET, RequestMethod.HEAD})
  public ResponseEntity<Void> redirect(@PathVariable String publicId) {
    URI destination = redirects.redirect(publicId, isGet());
    return ResponseEntity.status(HttpStatus.FOUND).location(destination).build();
  }

  @ExceptionHandler(BadgeRateLimitedException.class)
  public ResponseEntity<Void> rateLimited(BadgeRateLimitedException ex) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
        .build();
  }

  private static boolean isGet() {
    // RequestMethod is available via RequestContextHolder in real requests; MockMvc sets it.
    // Controllers receive separate invocations per method — use servlet request.
    var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
    if (attrs
        instanceof org.springframework.web.context.request.ServletRequestAttributes servletAttrs) {
      return "GET".equalsIgnoreCase(servletAttrs.getRequest().getMethod());
    }
    return true;
  }

  private static boolean isBot(String userAgent) {
    if (userAgent == null || userAgent.isBlank()) {
      return false;
    }
    String ua = userAgent.toLowerCase();
    return ua.contains("bot")
        || ua.contains("spider")
        || ua.contains("crawl")
        || ua.contains("github-camo");
  }
}
