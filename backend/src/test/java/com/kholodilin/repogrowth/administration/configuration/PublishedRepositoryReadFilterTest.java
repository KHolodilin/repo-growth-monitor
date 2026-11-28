package com.kholodilin.repogrowth.administration.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.identity.security.CurrentUserAccess;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class PublishedRepositoryReadFilterTest {

  CurrentUserAccess access;
  PublicationService publication;
  PublishedRepositoryReadFilter filter;

  @BeforeEach
  void setUp() {
    access = mock(CurrentUserAccess.class);
    publication = mock(PublicationService.class);
    filter = new PublishedRepositoryReadFilter(access, publication, JsonMapper.builder().build());
  }

  @Test
  void passesNonGetAndAdminReads() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletRequest post =
        new MockHttpServletRequest("POST", "/api/v1/admin/repositories/13");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(post, response, chain);
    verify(chain).doFilter(post, response);

    when(access.canSeePrivateRepositories()).thenReturn(true);
    MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/v1/admin/repositories/13");
    filter.doFilter(get, new MockHttpServletResponse(), chain);
    verify(publication, never()).allows(any(Long.class), any(PublicationService.Module.class));
  }

  @Test
  void anonymousGetRequiresPublishedDashboard() throws Exception {
    when(access.canSeePrivateRepositories()).thenReturn(false);
    when(publication.allows(13L, PublicationService.Module.DASHBOARD)).thenReturn(false);
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletRequest request =
        new MockHttpServletRequest("GET", "/api/v1/admin/repositories/13/traffic");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, chain);

    assertThat(response.getStatus()).isEqualTo(404);
    assertThat(response.getContentAsString()).contains("NOT_FOUND");
    verify(chain, never()).doFilter(any(), any());

    when(publication.allows(13L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    MockHttpServletResponse ok = new MockHttpServletResponse();
    filter.doFilter(request, ok, chain);
    verify(chain).doFilter(eq(request), eq(ok));
  }

  @Test
  void ignoresUnrelatedPaths() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/repositories/13");
    filter.doFilter(request, new MockHttpServletResponse(), chain);
    verify(chain).doFilter(any(), any());
    verify(publication, never()).allows(any(Long.class), any(PublicationService.Module.class));
  }
}
