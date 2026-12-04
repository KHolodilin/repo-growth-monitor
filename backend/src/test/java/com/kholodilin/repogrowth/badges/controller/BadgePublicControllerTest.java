package com.kholodilin.repogrowth.badges.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeImageService;
import com.kholodilin.repogrowth.badges.service.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import com.kholodilin.repogrowth.badges.service.BadgeWidgetService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

class BadgePublicControllerTest {
  BadgeImageService images;
  BadgeWidgetService widgets;
  BadgeRedirectService redirects;
  BadgeConfigValidator validator;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    images = mock(BadgeImageService.class);
    widgets = mock(BadgeWidgetService.class);
    redirects = mock(BadgeRedirectService.class);
    validator = mock(BadgeConfigValidator.class);
    BadgePublicController controller =
        new BadgePublicController(images, widgets, redirects, validator);
    mockMvc =
        standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(), controller)
            .build();
  }

  @Test
  void getImageTracksLoadWhileHeadDoesNot() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"etag\""));
    when(images.image(eq("abc"), isNull(), isNull(), eq(false)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"etag\""));

    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg"))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"etag\""));
    verify(images).image("abc", null, null, true);

    mockMvc.perform(head("/api/v1/badges/abc/image.svg")).andExpect(status().isOk());
    verify(images).image("abc", null, null, false);
  }

  @Test
  void redirectAndRateLimit() throws Exception {
    when(redirects.redirect("abc", true)).thenReturn(URI.create("https://app.example/owner"));
    mockMvc
        .perform(get("/api/v1/badges/abc/redirect"))
        .andExpect(status().isFound())
        .andExpect(header().string("Location", "https://app.example/owner"));

    when(images.image(any(), any(), any(), anyBoolean()))
        .thenThrow(new BadgeRateLimitedException(3));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "3"));
  }

  @Test
  void themeAndPeriodQueryAreValidated() throws Exception {
    when(validator.requireTheme("dark")).thenReturn(BadgeTheme.DARK);
    when(validator.requirePeriod("7d")).thenReturn(Period.D7);
    when(images.image(eq("abc"), eq(BadgeTheme.DARK), eq(Period.D7), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"e\""));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").param("theme", "dark").param("period", "7d"))
        .andExpect(status().isOk());
  }

  @Test
  void widgetHtmlServesTopRepositoriesDocument() throws Exception {
    when(widgets.widget(eq("top"), isNull(), isNull(), eq(true)))
        .thenReturn(
            new BadgeWidgetService.WidgetResult(
                "<!DOCTYPE html><html><body>Top repositories (30d)</body></html>", "\"w1\""));
    mockMvc
        .perform(get("/api/v1/badges/top/widget.html"))
        .andExpect(status().isOk())
        .andExpect(
            header().string("Content-Type", org.hamcrest.Matchers.containsString("text/html")))
        .andExpect(header().string("ETag", "\"w1\""));
    verify(widgets).widget("top", null, null, true);
  }

  @Test
  void notModifiedAndBotUserAgentSkipLoadTracking() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(false)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"etag\""));
    mockMvc
        .perform(
            get("/api/v1/badges/abc/image.svg")
                .header("If-None-Match", "\"etag\"")
                .header("User-Agent", "GitHub-Camo"))
        .andExpect(status().isNotModified());
    verify(images).image("abc", null, null, false);

    when(images.image(eq("abc"), isNull(), isNull(), eq(false)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"etag2\""));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").header("User-Agent", "googlebot/2.1"))
        .andExpect(status().isOk());
  }

  @Test
  void redirectHeadSkipsClickTracking() throws Exception {
    when(redirects.redirect("abc", false)).thenReturn(URI.create("https://app.example/owner"));
    mockMvc.perform(head("/api/v1/badges/abc/redirect")).andExpect(status().isFound());
  }
}
