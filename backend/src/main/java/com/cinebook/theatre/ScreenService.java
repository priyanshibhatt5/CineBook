package com.cinebook.theatre;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.theatre.TheatreDtos.CreateScreenRequest;
import com.cinebook.theatre.TheatreDtos.ScreenDto;
import com.cinebook.theatre.TheatreDtos.UpdateScreenRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScreenService {

    private final ScreenRepository screenRepository;
    private final PhysicalSeatRepository physicalSeatRepository;
    private final TheatreService theatreService;
    private final TheatreAccessPolicy theatreAccessPolicy;
    private final Clock clock;

    public ScreenService(
            ScreenRepository screenRepository,
            PhysicalSeatRepository physicalSeatRepository,
            TheatreService theatreService,
            TheatreAccessPolicy theatreAccessPolicy,
            Clock clock
    ) {
        this.screenRepository = screenRepository;
        this.physicalSeatRepository = physicalSeatRepository;
        this.theatreService = theatreService;
        this.theatreAccessPolicy = theatreAccessPolicy;
        this.clock = clock;
    }

    @Transactional
    public ScreenDto createScreen(UUID callerId, UUID theatreId, CreateScreenRequest request) {
        Theatre theatre = theatreService.requireExistingTheatre(theatreId);
        theatreService.requireManagerAccess(callerId, theatreId);

        String name = request.name().trim();
        if (screenRepository.existsByTheatreIdAndNameIgnoreCase(theatreId, name)) {
            throw new ApiException(
                    ApiErrorCode.DUPLICATE_SCREEN_NAME,
                    "Screen '" + name + "' already exists in this theatre."
            );
        }

        ScreenStatus status = request.status() == null ? ScreenStatus.ACTIVE : request.status();
        Screen saved = screenRepository.save(new Screen(
                UUID.randomUUID(),
                theatre,
                name,
                request.screenType().trim().toUpperCase(),
                request.totalRows(),
                request.totalCols(),
                status,
                Instant.now(clock)
        ));
        return ScreenDto.from(saved, 0L);
    }

    @Transactional(readOnly = true)
    public List<ScreenDto> listScreens(UUID callerId, UUID theatreId) {
        Theatre theatre = theatreService.requireExistingTheatre(theatreId);
        boolean canManage = callerId != null && theatreAccessPolicy.canManageTheatre(callerId, theatreId);
        if (!canManage && theatre.getStatus() != TheatreStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found.");
        }

        List<Screen> screens = canManage
                ? screenRepository.findByTheatreIdOrderByNameAsc(theatreId)
                : screenRepository.findByTheatreIdAndStatusOrderByNameAsc(theatreId, ScreenStatus.ACTIVE);

        if (screens.isEmpty()) {
            return List.of();
        }
        List<UUID> screenIds = screens.stream().map(Screen::getId).toList();
        Map<UUID, Long> seatCounts = new HashMap<>();
        for (Object[] row : physicalSeatRepository.countSeatsByScreenIds(screenIds)) {
            seatCounts.put((UUID) row[0], (Long) row[1]);
        }
        return screens.stream()
                .map(s -> ScreenDto.from(s, seatCounts.getOrDefault(s.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public ScreenDto getScreen(UUID callerId, UUID screenId) {
        Screen screen = requireExistingScreen(screenId);
        boolean canManage = callerId != null
                && theatreAccessPolicy.canManageTheatre(callerId, screen.getTheatre().getId());
        if (!canManage && (screen.getTheatre().getStatus() != TheatreStatus.ACTIVE
                || screen.getStatus() != ScreenStatus.ACTIVE)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Screen not found.");
        }
        long count = physicalSeatRepository.countSeatsByScreenIds(List.of(screenId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return ScreenDto.from(screen, count);
    }

    @Transactional
    public ScreenDto updateScreen(UUID callerId, UUID screenId, UpdateScreenRequest request) {
        Screen screen = requireExistingScreen(screenId);
        theatreService.requireManagerAccess(callerId, screen.getTheatre().getId());

        String name = request.name().trim();
        if (screenRepository.existsByTheatreIdAndNameIgnoreCaseAndIdNot(
                screen.getTheatre().getId(), name, screenId)) {
            throw new ApiException(
                    ApiErrorCode.DUPLICATE_SCREEN_NAME,
                    "Screen '" + name + "' already exists in this theatre."
            );
        }

        // Prevent shrinking grid below existing physical seat coordinates.
        int maxRow = physicalSeatRepository.findMaxGridRow(screenId);
        int maxCol = physicalSeatRepository.findMaxGridCol(screenId);
        if (maxRow >= request.totalRows() || maxCol >= request.totalCols()) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot shrink screen grid below existing physical seat positions."
            );
        }

        screen.updateDetails(
                name,
                request.screenType().trim().toUpperCase(),
                request.totalRows(),
                request.totalCols(),
                Instant.now(clock)
        );
        long count = physicalSeatRepository.countSeatsByScreenIds(List.of(screenId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return ScreenDto.from(screen, count);
    }

    @Transactional
    public ScreenDto updateScreenStatus(UUID callerId, UUID screenId, ScreenStatus newStatus) {
        Screen screen = requireExistingScreen(screenId);
        theatreService.requireManagerAccess(callerId, screen.getTheatre().getId());
        screen.updateStatus(newStatus, Instant.now(clock));
        long count = physicalSeatRepository.countSeatsByScreenIds(List.of(screenId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return ScreenDto.from(screen, count);
    }

    public Screen requireExistingScreen(UUID screenId) {
        return screenRepository.findWithTheatreById(screenId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Screen not found."));
    }
}
