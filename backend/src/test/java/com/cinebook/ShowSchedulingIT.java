package com.cinebook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cinebook.movie.Movie;
import com.cinebook.movie.MovieRepository;
import com.cinebook.show.Show;
import com.cinebook.show.ShowDtos.CreateShowRequest;
import com.cinebook.show.ShowRepository;
import com.cinebook.show.ShowSeat;
import com.cinebook.show.ShowSeatRepository;
import com.cinebook.show.ShowSeatStatus;
import com.cinebook.show.ShowService;
import com.cinebook.show.ShowStatus;
import com.cinebook.theatre.PhysicalSeat;
import com.cinebook.theatre.PhysicalSeatRepository;
import com.cinebook.theatre.Screen;
import com.cinebook.theatre.ScreenRepository;
import com.cinebook.theatre.SeatCategory;
import com.cinebook.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end Phase 3C Show Scheduling & Show-Specific Seat Inventory tests
 * against real PostgreSQL 16 (including exclusion constraint concurrency) + Redis 7.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class ShowSchedulingIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ShowService showService;
    @Autowired private ShowRepository showRepository;
    @Autowired private ShowSeatRepository showSeatRepository;
    @Autowired private MovieRepository movieRepository;
    @Autowired private ScreenRepository screenRepository;
    @Autowired private PhysicalSeatRepository physicalSeatRepository;
    @Autowired private UserRepository userRepository;

    @Test
    void fullShowLifecycleInventorySnapshotsOverlapAndPublicDiscovery() throws Exception {
        String adminToken = loginAs("admin@cinebook.local", "CineBook@123");
        String ownerToken = loginAs("owner@cinebook.local", "CineBook@123");
        String customerToken = loginAs("customer@cinebook.local", "CineBook@123");
        String staffToken = loginAs("staff@cinebook.local", "CineBook@123");

        // Create a dedicated theatre + screen + 3 physical seats (1 ACTIVE, 1 BLOCKED, 1 MAINTENANCE)
        String theatreId = createTheatre(ownerToken, "Phase3C Multiplex", "Pune");
        String screenId = createScreen(ownerToken, theatreId, "Screen P3C", "2D", 2, 3);
        MvcResult seatsRes = mockMvc.perform(post("/api/v1/screens/" + screenId + "/seats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "seats": [
                                    {"rowLabel":"A","seatNumber":1,"category":"REGULAR","status":"ACTIVE","gridRow":0,"gridCol":0},
                                    {"rowLabel":"A","seatNumber":2,"category":"PREMIUM","status":"BLOCKED","gridRow":0,"gridCol":1},
                                    {"rowLabel":"B","seatNumber":1,"category":"RECLINER","status":"MAINTENANCE","gridRow":1,"gridCol":0}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String seatA1Id = objectMapper.readTree(seatsRes.getResponse().getContentAsString())
                .get("seats").get(0).get("id").asText();

        // Pick a PUBLISHED movie from dev seed
        Movie movie = movieRepository.findAll().stream()
                .filter(m -> m.getStatus() == com.cinebook.movie.MovieStatus.PUBLISHED)
                .findFirst().orElseThrow();

        // CUSTOMER and STAFF cannot schedule shows
        Instant baseStart = Instant.now().plus(Duration.ofDays(10)).truncatedTo(ChronoUnit.MINUTES);
        Instant baseEnd = baseStart.plus(Duration.ofMinutes(movie.getDurationMinutes() + 15));
        for (String token : new String[]{customerToken, staffToken}) {
            mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/shows")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(showPayload(movie.getId().toString(), screenId, baseStart, baseEnd)))
                    .andExpect(status().isForbidden());
        }

        // Schedule Show 1 (SCHEDULED)
        MvcResult show1Res = mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/shows")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(showPayload(movie.getId().toString(), screenId, baseStart, baseEnd)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.totalSeats").value(3))
                .andExpect(jsonPath("$.availableSeats").value(1))
                .andExpect(jsonPath("$.startingPrice").value(240.00))
                .andReturn();
        String show1Id = objectMapper.readTree(show1Res.getResponse().getContentAsString()).get("id").asText();

        // Verify unique (show_id, seat_id) constraint in PostgreSQL
        Show show1Entity = showRepository.findById(UUID.fromString(show1Id)).orElseThrow();
        PhysicalSeat seatA1Entity = physicalSeatRepository.findById(UUID.fromString(seatA1Id)).orElseThrow();
        assertThatThrownBy(() -> showSeatRepository.saveAndFlush(new ShowSeat(
                UUID.randomUUID(), show1Entity, seatA1Entity, SeatCategory.REGULAR,
                new BigDecimal("240.00"), "INR", ShowSeatStatus.AVAILABLE, Instant.now()
        ))).isInstanceOf(DataIntegrityViolationException.class);

        // Mutating physical seat category must NOT change existing show_seats snapshot
        mockMvc.perform(patch("/api/v1/seats/" + seatA1Id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isOk());
        List<ShowSeat> show1Seats = showSeatRepository.findByShowIdWithPhysicalSeat(UUID.fromString(show1Id));
        ShowSeat snapA1 = show1Seats.stream().filter(s -> s.getSeat().getId().equals(UUID.fromString(seatA1Id))).findFirst().orElseThrow();
        assertThat(snapA1.getStatus()).isEqualTo(ShowSeatStatus.AVAILABLE);
        assertThat(snapA1.getCategorySnapshot()).isEqualTo(SeatCategory.REGULAR);

        // Public discovery must NOT show SCHEDULED show
        mockMvc.perform(get("/api/v1/shows/" + show1Id)).andExpect(status().isNotFound());
        LocalDate showDate = baseStart.atZone(ZoneOffset.UTC).toLocalDate();
        mockMvc.perform(get("/api/v1/movies/" + movie.getId() + "/shows")
                        .param("date", showDate.toString())
                        .param("city", "Pune"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        // Publish Show 1 -> now visible in public discovery
        mockMvc.perform(patch("/api/v1/shows/" + show1Id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/movies/" + movie.getId() + "/shows")
                        .param("date", showDate.toString())
                        .param("city", "Pune"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(show1Id));

        // Show seat map reports bookingEnabled = false
        mockMvc.perform(get("/api/v1/shows/" + show1Id + "/seats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingEnabled").value(false))
                .andExpect(jsonPath("$.totalSeats").value(3))
                .andExpect(jsonPath("$.availableSeats").value(1));

        // Pricing update modifies ONLY AVAILABLE seats
        mockMvc.perform(patch("/api/v1/shows/" + show1Id + "/pricing")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryPrices\":{\"REGULAR\":290.00,\"PREMIUM\":999.00}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedSeatCount").value(1))
                .andExpect(jsonPath("$.summary.startingPrice").value(290.00));

        // Overlapping show rejected (409 SHOW_OVERLAP)
        mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/shows")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(showPayload(movie.getId().toString(), screenId,
                                baseStart.plus(Duration.ofMinutes(30)),
                                baseEnd.plus(Duration.ofMinutes(30)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHOW_OVERLAP"));

        // Exact adjacent show (start == show1.end) IS allowed
        Instant adjEnd = baseEnd.plus(Duration.ofMinutes(movie.getDurationMinutes() + 15));
        mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/shows")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(showPayload(movie.getId().toString(), screenId, baseEnd, adjEnd)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        // Cancel Show 1 -> same slot can now be rescheduled AND public discovery excludes it
        mockMvc.perform(patch("/api/v1/shows/" + show1Id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/movies/" + movie.getId() + "/shows")
                        .param("date", showDate.toString())
                        .param("city", "Pune"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/shows")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(showPayload(movie.getId().toString(), screenId, baseStart, baseEnd)))
                .andExpect(status().isCreated());

        // Concurrency test: two simultaneous transactions target the exact same slot
        UUID ownerUserId = userRepository.findByEmailIgnoreCase("owner@cinebook.local").orElseThrow().getId();
        Instant raceStart = baseStart.plus(Duration.ofDays(5));
        Instant raceEnd = raceStart.plus(Duration.ofMinutes(movie.getDurationMinutes() + 15));
        CreateShowRequest raceReq = new CreateShowRequest(
                movie.getId(), UUID.fromString(screenId), raceStart, raceEnd, null, null, "INR",
                Map.of(SeatCategory.REGULAR, new BigDecimal("200.00"))
        );

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        try {
            Future<String> f1 = pool.submit(() -> attemptCreateShow(gate, ownerUserId, UUID.fromString(theatreId), raceReq));
            Future<String> f2 = pool.submit(() -> attemptCreateShow(gate, ownerUserId, UUID.fromString(theatreId), raceReq));
            gate.countDown();
            List<String> outcomes = List.of(f1.get(), f2.get());
            assertThat(outcomes).containsExactlyInAnyOrder("OK", "SHOW_OVERLAP");
        } finally {
            pool.shutdown();
        }

        // Cross-owner isolation: admin's private theatre cannot be scheduled by owner
        String adminTheatreId = createTheatre(adminToken, "Admin Exclusive", "Delhi");
        String adminScreenId = createScreen(adminToken, adminTheatreId, "Private 1", "IMAX", 2, 2);
        mockMvc.perform(post("/api/v1/theatres/" + adminTheatreId + "/shows")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(showPayload(movie.getId().toString(), adminScreenId, raceStart, raceEnd)))
                .andExpect(status().isForbidden());

        // Direct DB exclusion constraint check verifies PostgreSQL rejects raw overlapping insert
        Screen scEntity = screenRepository.findById(UUID.fromString(screenId)).orElseThrow();
        assertThatThrownBy(() -> showRepository.saveAndFlush(new Show(
                UUID.randomUUID(), movie, scEntity,
                raceStart.plus(Duration.ofMinutes(10)),
                raceEnd.plus(Duration.ofMinutes(10)),
                raceStart.minus(Duration.ofDays(1)),
                raceStart.minus(Duration.ofMinutes(10)),
                "INR", ShowStatus.SCHEDULED, Instant.now()
        ))).isInstanceOf(DataIntegrityViolationException.class);
    }

    private String attemptCreateShow(CountDownLatch gate, UUID callerId, UUID theatreId, CreateShowRequest request) {
        try {
            gate.await();
            showService.createShow(callerId, theatreId, request);
            return "OK";
        } catch (com.cinebook.shared.error.ApiException ex) {
            return ex.getErrorCode().name();
        } catch (Exception ex) {
            return ex.getClass().getSimpleName();
        }
    }

    private String createTheatre(String token, String name, String city) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/theatres")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "address": "1 Cinema Way",
                                  "city": "%s",
                                  "state": "State",
                                  "postalCode": "411001"
                                }
                                """.formatted(name, city)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createScreen(String token, String theatreId, String name, String type, int rows, int cols) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/theatres/" + theatreId + "/screens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\",\"screenType\":\"%s\",\"totalRows\":%d,\"totalCols\":%d}"
                                .formatted(name, type, rows, cols)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String showPayload(String movieId, String screenId, Instant start, Instant end) {
        return """
                {
                  "movieId": "%s",
                  "screenId": "%s",
                  "startTime": "%s",
                  "endTime": "%s",
                  "currency": "INR",
                  "categoryPrices": {
                    "REGULAR": 240.00,
                    "PREMIUM": 360.00,
                    "RECLINER": 550.00
                  }
                }
                """.formatted(movieId, screenId, start.toString(), end.toString());
    }

    private String loginAs(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
