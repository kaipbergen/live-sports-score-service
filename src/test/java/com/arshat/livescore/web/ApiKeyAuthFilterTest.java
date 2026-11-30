package com.arshat.livescore.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiKeyAuthFilterTest {

    @Test
    void disabledFilterNeverRejectsRegardlessOfHeader() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(false, "X-API-Key", "", new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(postMatches(null), response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void rejectsWriteRequestMissingTheHeaderWith401() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(true, "X-API-Key", "secret", new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(postMatches(null), response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("X-API-Key");
    }

    @Test
    void rejectsWriteRequestWithWrongKey() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(true, "X-API-Key", "secret", new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(postMatches("wrong-key"), response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void allowsWriteRequestWithCorrectKey() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(true, "X-API-Key", "secret", new ObjectMapper());
        FilterChain chain = (req, res) -> {};

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(postMatches("secret"), response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void neverGatesReadRequestsEvenWithoutTheHeader() throws Exception {
        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(true, "X-API-Key", "secret", new ObjectMapper());
        FilterChain chain = (req, res) -> {};
        MockHttpServletRequest getMatches = new MockHttpServletRequest("GET", "/matches/5");

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(getMatches, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void enabledWithoutAConfiguredKeyFailsFastAtConstruction() {
        assertThatThrownBy(() -> new ApiKeyAuthFilter(true, "X-API-Key", "", new ObjectMapper()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.security.api-key.value");
    }

    private MockHttpServletRequest postMatches(String apiKeyHeader) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/matches");
        if (apiKeyHeader != null) {
            request.addHeader("X-API-Key", apiKeyHeader);
        }
        return request;
    }
}
