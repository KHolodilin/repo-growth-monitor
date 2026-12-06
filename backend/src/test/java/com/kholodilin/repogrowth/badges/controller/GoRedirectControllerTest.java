package com.kholodilin.repogrowth.badges.controller;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import com.kholodilin.repogrowth.badges.service.BadgeRateLimitedException;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import com.kholodilin.repogrowth.common.api.GlobalExceptionHandler;
import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

class GoRedirectControllerTest {
  BadgeRedirectService redirects;
  MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    redirects = mock(BadgeRedirectService.class);
    GoRedirectController controller = new GoRedirectController(redirects);
    mockMvc =
        standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler(), controller)
            .build();
  }

  @Test
  void goAliasRedirectsAndHeadSkipsClickTracking() throws Exception {
    when(redirects.redirect("abc", true)).thenReturn(URI.create("https://app.example/owner"));
    when(redirects.redirect("abc", false)).thenReturn(URI.create("https://app.example/owner"));
    mockMvc
        .perform(get("/go/abc"))
        .andExpect(status().isFound())
        .andExpect(header().string("Location", "https://app.example/owner"));
    verify(redirects).redirect("abc", true);
    mockMvc.perform(head("/go/abc")).andExpect(status().isFound());
    verify(redirects).redirect("abc", false);
  }

  @Test
  void rateLimitReturnsRetryAfter() throws Exception {
    when(redirects.redirect(anyString(), anyBoolean())).thenThrow(new BadgeRateLimitedException(5));
    mockMvc
        .perform(get("/go/abc"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "5"));
  }
}
