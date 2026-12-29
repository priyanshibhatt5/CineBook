package com.cinebook.show;

import com.cinebook.shared.web.PageResponse;
import com.cinebook.show.ShowDtos.CreateShowRequest;
import com.cinebook.show.ShowDtos.ShowDto;
import com.cinebook.show.ShowDtos.ShowSeatMapDto;
import com.cinebook.show.ShowDtos.ShowSeatSummaryDto;
import com.cinebook.show.ShowDtos.UpdateShowPricingRequest;
import com.cinebook.show.ShowDtos.UpdateShowPricingResponse;
import com.cinebook.show.ShowDtos.UpdateShowRequest;
import com.cinebook.show.ShowDtos.UpdateShowStatusRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ShowController {

    private final ShowService showService;

    public ShowController(ShowService showService) {
        this.showService = showService;
    }

    @PostMapping("/theatres/{theatreId}/shows")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ResponseEntity<ShowDto> createShow(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID theatreId,
            @Valid @RequestBody CreateShowRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(showService.createShow(UUID.fromString(jwt.getSubject()), theatreId, request));
    }

    @GetMapping("/theatres/{theatreId}/shows")
    public PageResponse<ShowDto> listTheatreShows(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID theatreId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) UUID movieId,
            @RequestParam(required = false) ShowStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return showService.listTheatreShows(callerId, theatreId, date, zone, movieId, status, page, size);
    }

    @GetMapping("/movies/{movieId}/shows")
    public PageResponse<ShowDto> listMovieShows(
            @PathVariable UUID movieId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) UUID theatreId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return showService.listMovieShows(movieId, date, zone, city, theatreId, page, size);
    }

    @GetMapping("/shows/{showId}")
    public ShowDto getShow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID showId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return showService.getShow(callerId, showId);
    }

    @PutMapping("/shows/{showId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ShowDto updateShow(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID showId,
            @Valid @RequestBody UpdateShowRequest request
    ) {
        return showService.updateShow(UUID.fromString(jwt.getSubject()), showId, request);
    }

    @PatchMapping("/shows/{showId}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ShowDto updateShowStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID showId,
            @Valid @RequestBody UpdateShowStatusRequest request
    ) {
        return showService.updateShowStatus(UUID.fromString(jwt.getSubject()), showId, request.status());
    }

    @GetMapping("/shows/{showId}/seats")
    public ShowSeatMapDto getShowSeats(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID showId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return showService.getShowSeats(callerId, showId);
    }

    @GetMapping("/shows/{showId}/seat-summary")
    public ShowSeatSummaryDto getShowSeatSummary(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID showId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return showService.getShowSeatSummary(callerId, showId);
    }

    @PatchMapping("/shows/{showId}/pricing")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public UpdateShowPricingResponse updateShowPricing(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID showId,
            @Valid @RequestBody UpdateShowPricingRequest request
    ) {
        return showService.updateShowPricing(UUID.fromString(jwt.getSubject()), showId, request);
    }
}
