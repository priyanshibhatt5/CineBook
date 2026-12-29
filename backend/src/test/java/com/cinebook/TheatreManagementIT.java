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
 * End-to-end Phase 3B Theatre, Screen & Physical Seat integration + security tests
 * against real PostgreSQL 16 + Redis 7.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class TheatreManagementIT {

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
    void fullTheatreScreenSeatLifecycleAndOwnershipAuthorization() throws Exception {
        String adminToken = loginAs("admin@cinebook.local", "CineBook@123");
        String owner1Token = loginAs("owner@cinebook.local", "CineBook@123");
        String customerToken = loginAs("customer@cinebook.local", "CineBook@123");
        String staffToken = loginAs("staff@cinebook.local", "CineBook@123");

        // Create a second THEATRE_OWNER via register? No, public registration only grants CUSTOMER!
        // Create theatre as owner1 (frontend ownerUserId must be ignored)
        MvcResult createTheatreRes = mockMvc.perform(post("/api/v1/theatres")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Owner One Multiplex",
                                  "description": "Test multiplex",
                                  "address": "10 Main St",
                                  "city": "Hyderabad",
                                  "state": "Telangana",
                                  "postalCode": "500001",
                                  "ownerUserId": "%s"
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerEmail").value("owner@cinebook.local"))
                .andReturn();
        String theatreId = objectMapper.readTree(createTheatreRes.getResponse().getContentAsString()).get("id").asText();

        // CUSTOMER and STAFF cannot create or mutate theatres
        for (String token : new String[]{customerToken, staffToken}) {
            mockMvc.perform(post("/api/v1/theatres")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Illegal\",\"address\":\"X\",\"city\":\"Y\",\"state\":\"Z\",\"postalCode\":\"1\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch("/api/v1/theatres/" + theatreId + "/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isForbidden());
        }

        // ADMIN creates another theatre assigned to ADMIN itself (so owner1 cannot access it!)
        MvcResult adminTheatreRes = mockMvc.perform(post("/api/v1/theatres")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Admin Private Cinema",
                                  "address": "99 King Rd",
                                  "city": "Delhi",
                                  "state": "Delhi",
                                  "postalCode": "110001"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerEmail").value("admin@cinebook.local"))
                .andReturn();
        String adminTheatreId = objectMapper.readTree(adminTheatreRes.getResponse().getContentAsString()).get("id").asText();

        // owner1 MUST receive 403 when attempting to modify or add screens to admin's theatre
        mockMvc.perform(put("/api/v1/theatres/" + adminTheatreId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijack\",\"address\":\"X\",\"city\":\"Delhi\",\"state\":\"Delhi\",\"country\":\"India\",\"postalCode\":\"110001\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/theatres/" + adminTheatreId + "/screens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bad Screen\",\"screenType\":\"2D\",\"totalRows\":3,\"totalCols\":5}"))
                .andExpect(status().isForbidden());

        // owner1 creates a screen & duplicate name is rejected (409)
        MvcResult screenRes = mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/screens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Screen 1\",\"screenType\":\"4DX\",\"totalRows\":3,\"totalCols\":5}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.screenType").value("4DX"))
                .andReturn();
        String screenId = objectMapper.readTree(screenRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/screens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"screen 1\",\"screenType\":\"2D\",\"totalRows\":3,\"totalCols\":5}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SCREEN_NAME"));

        // Bulk seat creation with aisle gap at col 2
        MvcResult seatsRes = mockMvc.perform(post("/api/v1/screens/" + screenId + "/seats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "seats": [
                                    {"rowLabel":"A","seatNumber":1,"category":"REGULAR","gridRow":0,"gridCol":0},
                                    {"rowLabel":"A","seatNumber":2,"category":"REGULAR","gridRow":0,"gridCol":1},
                                    {"rowLabel":"A","seatNumber":3,"category":"PREMIUM","gridRow":0,"gridCol":3},
                                    {"rowLabel":"B","seatNumber":1,"category":"RECLINER","gridRow":1,"gridCol":0}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalSeats").value(4))
                .andExpect(jsonPath("$.informationalOnly").value(true))
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andReturn();
        JsonNode seatsJson = objectMapper.readTree(seatsRes.getResponse().getContentAsString());
        String seatA1Id = seatsJson.get("seats").get(0).get("id").asText();
        String seatA2Id = seatsJson.get("seats").get(1).get("id").asText();
        String seatA3Id = seatsJson.get("seats").get(2).get("id").asText();
        String seatB1Id = seatsJson.get("seats").get(3).get("id").asText();

        // Duplicate seat rejected (409)
        mockMvc.perform(post("/api/v1/screens/" + screenId + "/seats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seats\":[{\"rowLabel\":\"A\",\"seatNumber\":1,\"category\":\"REGULAR\",\"gridRow\":2,\"gridCol\":0}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SEAT"));

        // Safe layout swap & identity preservation (swap A1 & A2 positions/labels)
        MvcResult swappedRes = mockMvc.perform(put("/api/v1/screens/" + screenId + "/seats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "seats": [
                                    {"id":"%s","rowLabel":"A","seatNumber":2,"displayLabel":"A2","category":"PREMIUM","gridRow":0,"gridCol":1},
                                    {"id":"%s","rowLabel":"A","seatNumber":1,"displayLabel":"A1","category":"REGULAR","gridRow":0,"gridCol":0},
                                    {"id":"%s","rowLabel":"A","seatNumber":3,"displayLabel":"A3","category":"PREMIUM","gridRow":0,"gridCol":3},
                                    {"id":"%s","rowLabel":"B","seatNumber":1,"displayLabel":"B1","category":"RECLINER","gridRow":1,"gridCol":0}
                                  ]
                                }
                                """.formatted(seatA1Id, seatA2Id, seatA3Id, seatB1Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSeats").value(4))
                .andReturn();
        assertThat(swappedRes.getResponse().getContentAsString()).contains(seatA1Id);

        // Silent deletion rejected (409)
        mockMvc.perform(put("/api/v1/screens/" + screenId + "/seats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seats\":[{\"id\":\"%s\",\"rowLabel\":\"A\",\"seatNumber\":1,\"category\":\"REGULAR\",\"gridRow\":0,\"gridCol\":0}]}".formatted(seatA2Id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        // Block & maintenance seat status update
        mockMvc.perform(patch("/api/v1/seats/" + seatB1Id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"MAINTENANCE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MAINTENANCE"));

        // Unauthenticated customer can browse ACTIVE theatre & layout (owner info hidden)
        mockMvc.perform(get("/api/v1/theatres/" + theatreId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerEmail").doesNotExist());

        mockMvc.perform(get("/api/v1/screens/" + screenId + "/seats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSeats").value(4))
                .andExpect(jsonPath("$.informationalOnly").value(true));

        // ADMIN suspends theatre; public can no longer view it; owner cannot reactivate it
        mockMvc.perform(patch("/api/v1/theatres/" + theatreId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/theatres/" + theatreId))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/theatres/" + theatreId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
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
