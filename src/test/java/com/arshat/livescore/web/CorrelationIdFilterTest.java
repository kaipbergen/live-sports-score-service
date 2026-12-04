package com.arshat.livescore.web;

import com.arshat.livescore.logging.CorrelationIdContext;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void generatesACorrelationIdWhenCallerSendsNone() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        String responseHeader = response.getHeader(CorrelationIdContext.HTTP_HEADER);
        assertThat(responseHeader).isNotBlank();
        verify(chain).doFilter(request, response);
    }

    @Test
    void reusesTheCallersCorrelationIdHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdContext.HTTP_HEADER, "caller-supplied-id");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getHeader(CorrelationIdContext.HTTP_HEADER)).isEqualTo("caller-supplied-id");
    }

    @Test
    void putsTheCorrelationIdInMdcWhileTheChainRunsThenClearsIt() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdContext.HTTP_HEADER, "mdc-check-id");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) ->
                assertThat(MDC.get(CorrelationIdContext.MDC_KEY)).isEqualTo("mdc-check-id");

        filter.doFilter(request, response, chain);

        assertThat(MDC.get(CorrelationIdContext.MDC_KEY)).isNull();
    }
}
