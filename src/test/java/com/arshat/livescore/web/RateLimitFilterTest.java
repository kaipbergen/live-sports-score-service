package com.arshat.livescore.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    @Test
    void allowsRequestsUpToTheConfiguredCapacity() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 3, 0.0001, new ObjectMapper());
        AtomicInteger passedThrough = new AtomicInteger();
        FilterChain chain = (req, res) -> passedThrough.incrementAndGet();

        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(postEventsRequest("10.0.0.1"), response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        assertThat(passedThrough.get()).isEqualTo(3);
    }

    @Test
    void rejectsTheRequestThatExceedsCapacityWith429() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 2, 0.0001, new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        filter.doFilter(postEventsRequest("10.0.0.2"), new MockHttpServletResponse(), chain);
        filter.doFilter(postEventsRequest("10.0.0.2"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse third = new MockHttpServletResponse();
        filter.doFilter(postEventsRequest("10.0.0.2"), third, chain);

        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(third.getContentAsString()).contains("Rate limit exceeded");
        assertThat(third.getHeader("Retry-After")).isNotNull();
    }

    @Test
    void tracksBucketsPerClientIpIndependently() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 0.0001, new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(postEventsRequest("10.0.0.3"), first, chain);
        assertThat(first.getStatus()).isEqualTo(200);

        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(postEventsRequest("10.0.0.4"), otherClient, chain);
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void refillsTokensOverTime() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 1000.0, new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        filter.doFilter(postEventsRequest("10.0.0.5"), new MockHttpServletResponse(), chain);

        Thread.sleep(50);

        MockHttpServletResponse afterRefill = new MockHttpServletResponse();
        filter.doFilter(postEventsRequest("10.0.0.5"), afterRefill, chain);
        assertThat(afterRefill.getStatus()).isEqualTo(200);
    }

    @Test
    void onlyAppliesToPostMatchesEvents() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 0.0001, new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletRequest getMatches = new MockHttpServletRequest("GET", "/matches");
        getMatches.setRemoteAddr("10.0.0.6");
        filter.doFilter(getMatches, new MockHttpServletResponse(), chain);
        filter.doFilter(getMatches, new MockHttpServletResponse(), chain);

        MockHttpServletResponse third = new MockHttpServletResponse();
        filter.doFilter(getMatches, third, chain);
        assertThat(third.getStatus()).isEqualTo(200);
    }

    @Test
    void disabledFilterNeverRejects() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(false, 1, 0.0001, new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        filter.doFilter(postEventsRequest("10.0.0.7"), new MockHttpServletResponse(), chain);
        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(postEventsRequest("10.0.0.7"), second, chain);

        assertThat(second.getStatus()).isEqualTo(200);
    }

    private MockHttpServletRequest postEventsRequest(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/matches/42/events");
        request.setRemoteAddr(remoteAddr);
        return request;
    }
}
