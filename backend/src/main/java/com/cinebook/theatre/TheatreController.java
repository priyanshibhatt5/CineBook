package com.cinebook.theatre;

import com.cinebook.shared.web.PageResponse;
import com.cinebook.theatre.TheatreDtos.CreateTheatreRequest;
import com.cinebook.theatre.TheatreDtos.TheatreDetailDto;
import com.cinebook.theatre.TheatreDtos.TheatreSummaryDto;
import com.cinebook.theatre.TheatreDtos.UpdateTheatreRequest;
import com.cinebook.theatre.TheatreDtos.UpdateTheatreStatusRequest;
import jakarta.validation.Valid;
import java.util.UUID;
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
@RequestMapping("/api/v1/theatres")
public class TheatreController {

    private final TheatreService theatreService;

    public TheatreController(TheatreService theatreService) {
        this.theatreService = theatreService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ResponseEntity<TheatreDetailDto> createTheatre(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateTheatreRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(theatreService.createTheatre(UUID.fromString(jwt.getSubject()), request));
    }

    @GetMapping
    public PageResponse<TheatreSummaryDto> listTheatres(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TheatreStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return theatreService.listTheatres(callerId, city, q, status, page, size);
    }

    @GetMapping("/{id}")
    public TheatreDetailDto getTheatre(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return theatreService.getTheatre(callerId, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public TheatreDetailDto updateTheatre(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTheatreRequest request
    ) {
        return theatreService.updateTheatre(UUID.fromString(jwt.getSubject()), id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public TheatreDetailDto updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTheatreStatusRequest request
    ) {
        return theatreService.updateTheatreStatus(UUID.fromString(jwt.getSubject()), id, request.status());
    }
}
