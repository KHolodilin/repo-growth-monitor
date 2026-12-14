package com.kholodilin.repogrowth.badges.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeImageService;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import com.kholodilin.repogrowth.badges.service.BadgeWidgetService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;

class BadgePublicControllerMutationTest {
  BadgeImageService images;
  BadgeRedirectService redirects;
  BadgeConfigValidator validator;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    images = mock(BadgeImageService.class);
    redirects = mock(BadgeRedirectService.class);
    validator = mock(BadgeConfigValidator.class);
    mockMvc =
        standaloneSetup(
                new BadgePublicController(
                    images, mock(BadgeWidgetService.class), redirects, validator))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void getReturnsSvgBodyWhileHeadOmitsBodyAndSkipsLoad() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg id='g'/>", "\"e1\""));
    when(images.image(eq("abc"), isNull(), isNull(), eq(false)))
        .thenReturn(new BadgeImageService.ImageResult("<svg id='h'/>", "\"e1\""));

    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg"))
        .andExpect(status().isOk())
        .andExpect(content().string("<svg id='g'/>"))
        .andExpect(
            header()
                .string(
                    "Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'"));
    verify(images).image("abc", null, null, true);

    mockMvc
        .perform(head("/api/v1/badges/abc/image.svg"))
        .andExpect(status().isOk())
        .andExpect(content().string(""));
    verify(images).image("abc", null, null, false);
  }

  @Test
  void themeAndPeriodNullSkipValidationCalls() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"e\""));
    mockMvc.perform(get("/api/v1/badges/abc/image.svg")).andExpect(status().isOk());
    verify(validator, never()).requireTheme(org.mockito.ArgumentMatchers.anyString());
    verify(validator, never()).requirePeriod(org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void themeAndPeriodPresentAreParsedAndForwarded() throws Exception {
    when(validator.requireTheme("dark")).thenReturn(BadgeTheme.DARK);
    when(validator.requirePeriod("7d")).thenReturn(Period.D7);
    when(images.image(eq("abc"), eq(BadgeTheme.DARK), eq(Period.D7), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"e\""));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").param("theme", "dark").param("period", "7d"))
        .andExpect(status().isOk());
    verify(validator).requireTheme("dark");
    verify(validator).requirePeriod("7d");
    verify(images).image("abc", BadgeTheme.DARK, Period.D7, true);
  }

  @Test
  void etagMismatchReturnsBodyWhileMatchReturnsNotModified() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"fresh\""));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").header("If-None-Match", "\"stale\""))
        .andExpect(status().isOk())
        .andExpect(content().string("<svg/>"));

    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").header("If-None-Match", "\"fresh\""))
        .andExpect(status().isNotModified())
        .andExpect(content().string(""));
  }

  @ParameterizedTest
  @ValueSource(strings = {"Googlebot/2.1", "SomeSpider", "webcrawl/1", "GitHub-Camo proxy"})
  void botUserAgentsSkipLoadTracking(String ua) throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(false)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"e\""));
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").header("User-Agent", ua))
        .andExpect(status().isOk());
    verify(images).image("abc", null, null, false);
  }

  @Test
  void blankAndMissingUserAgentStillTrackOnGet() throws Exception {
    when(images.image(eq("abc"), isNull(), isNull(), eq(true)))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"e\""));
    mockMvc.perform(get("/api/v1/badges/abc/image.svg")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/badges/abc/image.svg").header("User-Agent", "   "))
        .andExpect(status().isOk());
    verify(images, org.mockito.Mockito.times(2)).image("abc", null, null, true);
  }

  @Test
  void redirectGetTracksWhileHeadDoesNot() throws Exception {
    when(redirects.redirect("abc", true)).thenReturn(URI.create("https://app.example/o"));
    when(redirects.redirect("abc", false)).thenReturn(URI.create("https://app.example/o"));
    mockMvc.perform(get("/api/v1/badges/abc/redirect")).andExpect(status().isFound());
    verify(redirects).redirect("abc", true);
    mockMvc.perform(head("/api/v1/badges/abc/redirect")).andExpect(status().isFound());
    verify(redirects).redirect("abc", false);
  }
}
