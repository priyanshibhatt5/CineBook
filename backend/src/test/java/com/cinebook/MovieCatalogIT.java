package com.cinebook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end Phase 3A Movie Catalog & Genre Management integration + security tests
 * against real PostgreSQL 16 + Redis 7.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class MovieCatalogIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void movieCatalogCrudVisibilitySearchPaginationAndRbac() throws Exception {
        String adminToken = loginAs("admin@cinebook.local", "CineBook@123");
        String customerToken = loginAs("customer@cinebook.local", "CineBook@123");
        String ownerToken = loginAs("owner@cinebook.local", "CineBook@123");
        String staffToken = loginAs("staff@cinebook.local", "CineBook@123");

        // 1. Public genres list works without authentication
        MvcResult genresResult = mockMvc.perform(get("/api/v1/genres"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode genres = objectMapper.readTree(genresResult.getResponse().getContentAsString());
        assertThat(genres.size()).isGreaterThanOrEqualTo(10);
        String sciFiId = "22222222-2222-2222-2222-222222222208";

        // 2. CUSTOMER, THEATRE_OWNER, STAFF cannot access ADMIN movie/genre endpoints (403)
        String createPayload = """
                {
                  "title": "IT Quantum Horizon",
                  "slug": "it-quantum-horizon",
                  "description": "Integration test movie exploring quantum timelines across galaxies.",
                  "posterUrl": "https://example.com/quantum.jpg",
                  "trailerUrl": "https://example.com/trailer",
                  "durationMinutes": 140,
                  "releaseDate": "2027-02-14",
                  "ageRating": "UA-13+",
                  "language": "Malayalam",
                  "genreIds": ["%s"],
                  "status": "DRAFT"
                }
                """.formatted(sciFiId);

        for (String token : new String[]{customerToken, ownerToken, staffToken}) {
            mockMvc.perform(post("/api/v1/admin/movies")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createPayload))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

            mockMvc.perform(post("/api/v1/admin/genres")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Cyberpunk\"}"))
                    .andExpect(status().isForbidden());
        }

        // 3. ADMIN can create a genre and duplicate is rejected (409)
        String customGenreName = "Indie-" + UUID.randomUUID().toString().substring(0, 6);
        mockMvc.perform(post("/api/v1/admin/genres")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\"}".formatted(customGenreName)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(customGenreName));

        mockMvc.perform(post("/api/v1/admin/genres")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\"}".formatted(customGenreName.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_GENRE"));

        // 4. ADMIN creates DRAFT movie; duplicate slug rejected (409)
        MvcResult createResult = mockMvc.perform(post("/api/v1/admin/movies")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.genres[0].normalizedName").value("sci-fi"))
                .andReturn();
        String movieId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/admin/movies")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_MOVIE_SLUG"));

        // 5. Unpublished DRAFT movie is hidden from public endpoints
        mockMvc.perform(get("/api/v1/movies/" + movieId))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/movies").param("q", "Quantum Horizon"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));

        mockMvc.perform(get("/api/v1/movies").param("status", "DRAFT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        // ADMIN can still see DRAFT movie
        mockMvc.perform(get("/api/v1/admin/movies")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("q", "Quantum Horizon"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));

        // 6. ADMIN publishes movie; now publicly searchable, filterable, sortable, paginated
        mockMvc.perform(patch("/api/v1/admin/movies/" + movieId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/movies")
                        .param("q", "quantum")
                        .param("genre", "Sci-Fi")
                        .param("language", "malayalam")
                        .param("page", "0")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(movieId))
                .andExpect(jsonPath("$.items[0].description").doesNotExist()); // summary DTO, not entity

        // 7. ADMIN updates movie details
        mockMvc.perform(put("/api/v1/admin/movies/" + movieId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "IT Quantum Horizon Director Cut",
                                  "slug": "it-quantum-horizon",
                                  "description": "Extended integration test movie exploring quantum timelines.",
                                  "posterUrl": "https://example.com/quantum-v2.jpg",
                                  "trailerUrl": "https://example.com/trailer-v2",
                                  "durationMinutes": 152,
                                  "releaseDate": "2027-02-14",
                                  "ageRating": "UA-16+",
                                  "language": "Malayalam",
                                  "genreIds": ["%s"]
                                }
                                """.formatted(sciFiId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("IT Quantum Horizon Director Cut"))
                .andExpect(jsonPath("$.durationMinutes").value(152));

        // 8. Unauthenticated public detail returns full MovieDetailDto
        mockMvc.perform(get("/api/v1/movies/" + movieId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("IT Quantum Horizon Director Cut"))
                .andExpect(jsonPath("$.trailerUrl").value("https://example.com/trailer-v2"));

        // 9. ADMIN archives movie; disappears from public catalog again
        mockMvc.perform(patch("/api/v1/admin/movies/" + movieId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ARCHIVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        mockMvc.perform(get("/api/v1/movies/" + movieId))
                .andExpect(status().isNotFound());
    }

    private String loginAs(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }
}
