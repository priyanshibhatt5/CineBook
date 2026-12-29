package com.cinebook.theatre;

import com.cinebook.theatre.TheatreDtos.BulkSeatsRequest;
import com.cinebook.theatre.TheatreDtos.PhysicalSeatDto;
import com.cinebook.theatre.TheatreDtos.ScreenSeatLayoutDto;
import com.cinebook.theatre.TheatreDtos.UpdateSeatStatusRequest;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PhysicalSeatController {

    private final PhysicalSeatService physicalSeatService;

    public PhysicalSeatController(PhysicalSeatService physicalSeatService) {
        this.physicalSeatService = physicalSeatService;
    }

    @PostMapping("/screens/{screenId}/seats")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ResponseEntity<ScreenSeatLayoutDto> createSeats(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID screenId,
            @Valid @RequestBody BulkSeatsRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(physicalSeatService.createSeats(UUID.fromString(jwt.getSubject()), screenId, request));
    }

    @GetMapping("/screens/{screenId}/seats")
    public ScreenSeatLayoutDto getSeatLayout(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID screenId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return physicalSeatService.getSeatLayout(callerId, screenId);
    }

    @PutMapping("/screens/{screenId}/seats")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ScreenSeatLayoutDto updateLayout(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID screenId,
            @Valid @RequestBody BulkSeatsRequest request
    ) {
        return physicalSeatService.updateLayout(UUID.fromString(jwt.getSubject()), screenId, request);
    }

    @PatchMapping("/seats/{seatId}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public PhysicalSeatDto updateSeatStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID seatId,
            @Valid @RequestBody UpdateSeatStatusRequest request
    ) {
        return physicalSeatService.updateSeatStatus(UUID.fromString(jwt.getSubject()), seatId, request.status());
    }
}
