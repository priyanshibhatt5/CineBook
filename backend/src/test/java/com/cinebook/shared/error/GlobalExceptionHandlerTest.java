package com.cinebook.shared.error;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cinebook.shared.web.TraceIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-28T16:30:00Z");

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler(fixedClock))
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    void mapsApiExceptionToProblemDetail() throws Exception {
        mockMvc.perform(get("/test/conflict").header(TraceIdFilter.HEADER_TRACE_ID, "trace-123"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SEAT_ALREADY_LOCKED"))
                .andExpect(jsonPath("$.title").value("One or more seats are already locked"))
                .andExpect(jsonPath("$.detail").value("Seats are held by another user."))
                .andExpect(jsonPath("$.traceId").value("trace-123"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_NOW.toString()))
                .andExpect(jsonPath("$.details.seatIds[0]").value("A1"));
    }

    @Test
    void mapsValidationErrorWithFieldDetails() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.fields", hasSize(1)))
                .andExpect(jsonPath("$.details.fields[0].field").value("name"));
    }

    @Test
    void hidesInternalExceptionDetails() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred. Reference the traceId when contacting support."));
    }

    @RestController
    static class TestController {

        @GetMapping("/test/conflict")
        String conflict() {
            throw new ApiException(
                    ApiErrorCode.SEAT_ALREADY_LOCKED,
                    "Seats are held by another user.",
                    Map.of("seatIds", List.of("A1"))
            );
        }

        @PostMapping("/test/validate")
        String validate(@Valid @RequestBody SampleRequest request) {
            return request.name();
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("sensitive internal detail");
        }
    }

    record SampleRequest(@NotBlank(message = "must not be blank") String name) {
    }
}
