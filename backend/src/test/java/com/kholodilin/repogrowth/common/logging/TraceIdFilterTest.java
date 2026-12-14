package com.kholodilin.repogrowth.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.kholodilin.repogrowth.common.api.AppHttpHeaders;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdFilterTest {

  @Test
  void sanitizesBlankOverlongAndValidTraceIds() throws Exception {
    TraceIdFilter filter = new TraceIdFilter();
    FilterChain chain = mock(FilterChain.class);

    MockHttpServletRequest blank = new MockHttpServletRequest();
    blank.addHeader(AppHttpHeaders.TRACE_ID, "  ");
    MockHttpServletResponse blankResponse = new MockHttpServletResponse();
    filter.doFilter(blank, blankResponse, chain);
    assertThat(blankResponse.getHeader(AppHttpHeaders.TRACE_ID)).isNotBlank();

    MockHttpServletRequest overlong = new MockHttpServletRequest();
    overlong.addHeader(AppHttpHeaders.TRACE_ID, "x".repeat(129));
    MockHttpServletResponse overlongResponse = new MockHttpServletResponse();
    filter.doFilter(overlong, overlongResponse, chain);
    assertThat(overlongResponse.getHeader(AppHttpHeaders.TRACE_ID)).isNotEqualTo("x".repeat(129));

    MockHttpServletRequest dirty = new MockHttpServletRequest();
    dirty.addHeader(AppHttpHeaders.TRACE_ID, "abc\r\ndef");
    MockHttpServletResponse dirtyResponse = new MockHttpServletResponse();
    filter.doFilter(dirty, dirtyResponse, chain);
    assertThat(dirtyResponse.getHeader(AppHttpHeaders.TRACE_ID)).isEqualTo("abcdef");

    MockHttpServletRequest onlyBreaks = new MockHttpServletRequest();
    onlyBreaks.addHeader(AppHttpHeaders.TRACE_ID, "\n\r");
    MockHttpServletResponse onlyBreaksResponse = new MockHttpServletResponse();
    filter.doFilter(onlyBreaks, onlyBreaksResponse, chain);
    assertThat(onlyBreaksResponse.getHeader(AppHttpHeaders.TRACE_ID)).isNotBlank();

    verify(chain, org.mockito.Mockito.times(4))
        .doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
  }
}
