package com.cinebook.theatre;

import com.cinebook.theatre.TheatreDtos.CreateScreenRequest;
import com.cinebook.theatre.TheatreDtos.ScreenDto;
import com.cinebook.theatre.TheatreDtos.UpdateScreenRequest;
import com.cinebook.theatre.TheatreDtos.UpdateScreenStatusRequest;
import jakarta.validation.Valid;
import java.util.List;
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
public class ScreenController {

    private final ScreenService screenService;

    public ScreenController(ScreenService screenService) {
        this.screenService = screenService;
    }

    @PostMapping("/theatres/{theatreId}/screens")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ResponseEntity<ScreenDto> createScreen(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID theatreId,
            @Valid @RequestBody CreateScreenRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(screenService.createScreen(UUID.fromString(jwt.getSubject()), theatreId, request));
    }

    @GetMapping("/theatres/{theatreId}/screens")
    public List<ScreenDto> listScreens(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID theatreId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return screenService.listScreens(callerId, theatreId);
    }

    @GetMapping("/screens/{screenId}")
    public ScreenDto getScreen(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID screenId) {
        UUID callerId = jwt == null ? null : UUID.fromString(jwt.getSubject());
        return screenService.getScreen(callerId, screenId);
    }

    @PutMapping("/screens/{screenId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ScreenDto updateScreen(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID screenId,
            @Valid @RequestBody UpdateScreenRequest request
    ) {
        return screenService.updateScreen(UUID.fromString(jwt.getSubject()), screenId, request);
    }

    @PatchMapping("/screens/{screenId}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'THEATRE_OWNER')")
    public ScreenDto updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID screenId,
            @Valid @RequestBody UpdateScreenStatusRequest request
    ) {
        return screenService.updateScreenStatus(UUID.fromString(jwt.getSubject()), screenId, request.status());
    }
}
