package com.arshat.livescore.dto;

import com.arshat.livescore.domain.EventType;
import com.arshat.livescore.domain.MatchStatus;
import com.arshat.livescore.domain.TeamSide;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.boot.test.json.JacksonTester;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.skyscreamer.jsonassert.JSONCompareMode.STRICT;

/**
 * Pins the exact JSON shape of the response DTOs that external clients
 * consume. These aren't behavior tests - they exist so that renaming,
 * reordering, or dropping a field (which would silently break a consumer
 * relying on it) shows up as a failing test instead of an unreviewed diff in
 * a REST response nobody was watching.
 *
 * If a field genuinely needs to change, update the expected JSON here in the
 * same commit - that's the point: it forces the change to be a deliberate,
 * visible part of the diff.
 */
@JsonTest
class DtoContractTest {

    @Autowired
    private JacksonTester<MatchResponse> matchResponseJson;

    @Autowired
    private JacksonTester<ScoreResponse> scoreResponseJson;

    @Autowired
    private JacksonTester<EventResponse> eventResponseJson;

    @Autowired
    private JacksonTester<EventAcceptedResponse> eventAcceptedResponseJson;

    @Autowired
    private JacksonTester<PageResponse<MatchResponse>> pageResponseJson;

    private static final Instant T1 = Instant.parse("2026-07-20T18:00:00Z");
    private static final Instant T2 = Instant.parse("2026-07-20T18:05:00Z");
    private static final Instant T3 = Instant.parse("2026-07-20T18:10:00Z");

    @Test
    void matchResponseShape() throws Exception {
        MatchResponse response = new MatchResponse(1L, "Zenit", "CSKA", MatchStatus.LIVE, T1, T2, T3);

        assertThat(matchResponseJson.write(response)).isEqualToJson("""
                {
                  "id": 1,
                  "homeTeam": "Zenit",
                  "awayTeam": "CSKA",
                  "status": "LIVE",
                  "startTime": "2026-07-20T18:00:00Z",
                  "createdAt": "2026-07-20T18:05:00Z",
                  "updatedAt": "2026-07-20T18:10:00Z"
                }
                """, STRICT);
    }

    @Test
    void scoreResponseShape() throws Exception {
        ScoreResponse response = new ScoreResponse(1L, "Zenit", "CSKA", 2, 1, MatchStatus.LIVE, T3);

        assertThat(scoreResponseJson.write(response)).isEqualToJson("""
                {
                  "matchId": 1,
                  "homeTeam": "Zenit",
                  "awayTeam": "CSKA",
                  "homeGoals": 2,
                  "awayGoals": 1,
                  "status": "LIVE",
                  "updatedAt": "2026-07-20T18:10:00Z"
                }
                """, STRICT);
    }

    @Test
    void eventResponseShape() throws Exception {
        UUID eventId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        EventResponse response = new EventResponse(eventId, EventType.GOAL, TeamSide.HOME, "Ivanov", 12, T1);

        assertThat(eventResponseJson.write(response)).isEqualToJson("""
                {
                  "eventId": "11111111-1111-1111-1111-111111111111",
                  "type": "GOAL",
                  "team": "HOME",
                  "player": "Ivanov",
                  "minute": 12,
                  "createdAt": "2026-07-20T18:00:00Z"
                }
                """, STRICT);
    }

    @Test
    void eventAcceptedResponseShape() throws Exception {
        UUID eventId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        EventAcceptedResponse response = new EventAcceptedResponse(eventId, "ACCEPTED");

        assertThat(eventAcceptedResponseJson.write(response)).isEqualToJson("""
                {
                  "eventId": "22222222-2222-2222-2222-222222222222",
                  "status": "ACCEPTED"
                }
                """, STRICT);
    }

    @Test
    void pageResponseShape() throws Exception {
        MatchResponse match = new MatchResponse(1L, "Zenit", "CSKA", MatchStatus.LIVE, T1, T2, T3);
        PageResponse<MatchResponse> response = new PageResponse<>(List.of(match), 0, 20, 1, 1);

        assertThat(pageResponseJson.write(response)).isEqualToJson("""
                {
                  "content": [
                    {
                      "id": 1,
                      "homeTeam": "Zenit",
                      "awayTeam": "CSKA",
                      "status": "LIVE",
                      "startTime": "2026-07-20T18:00:00Z",
                      "createdAt": "2026-07-20T18:05:00Z",
                      "updatedAt": "2026-07-20T18:10:00Z"
                    }
                  ],
                  "page": 0,
                  "size": 20,
                  "totalElements": 1,
                  "totalPages": 1
                }
                """, STRICT);
    }
}
