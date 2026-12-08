package com.arshat.livescore.web;

import com.arshat.livescore.dto.PageResponse;
import com.arshat.livescore.service.MatchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the @Validated page/size bounds on the list endpoints - request
 * parameter constraints (as opposed to @Valid request bodies) only get
 * enforced through a real method-validation proxy, so a WebMvcTest slice is
 * used instead of a bare standalone MockMvc setup.
 */
@WebMvcTest(MatchController.class)
class MatchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MatchService matchService;

    @Test
    void rejectsNegativePageWithBadRequest() throws Exception {
        mockMvc.perform(get("/matches").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void rejectsZeroSizeWithBadRequest() throws Exception {
        mockMvc.perform(get("/matches").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsSizeAboveTheMaxPageSizeWithBadRequest() throws Exception {
        mockMvc.perform(get("/matches").param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void acceptsSizeAtTheMaxPageSize() throws Exception {
        when(matchService.getMatches(any(Pageable.class), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 100, 0, 0));

        mockMvc.perform(get("/matches").param("size", "100"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsOutOfRangeSizeOnTheEventsEndpointToo() throws Exception {
        mockMvc.perform(get("/matches/1/events").param("size", "1000"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void defaultPagingStillWorks() throws Exception {
        when(matchService.getMatches(any(Pageable.class), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/matches"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"));
    }
}
