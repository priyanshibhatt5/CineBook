package com.cinebook.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @Test
    void generatesTraceIdAndClearsMdc() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        final String[] capturedMdc = new String[1];
        FilterChain chain = (req, res) -> capturedMdc[0] = MDC.get(TraceIdFilter.MDC_TRACE_ID);

        filter.doFilter(request, response, chain);

        String header = response.getHeader(TraceIdFilter.HEADER_TRACE_ID);
        assertThat(header).isNotBlank();
        assertThat(capturedMdc[0]).isEqualTo(header);
        assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isNull();
    }

    @Test
    void propagatesIncomingTraceId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.HEADER_TRACE_ID, "custom-trace-42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        FilterChain chain = (req, res) ->
                assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isEqualTo("custom-trace-42");

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(TraceIdFilter.HEADER_TRACE_ID)).isEqualTo("custom-trace-42");
        assertThat(MDC.get(TraceIdFilter.MDC_TRACE_ID)).isNull();
    }
}
