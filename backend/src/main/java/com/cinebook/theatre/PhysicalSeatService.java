package com.cinebook.theatre;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.theatre.TheatreDtos.BulkSeatsRequest;
import com.cinebook.theatre.TheatreDtos.PhysicalSeatDto;
import com.cinebook.theatre.TheatreDtos.ScreenSeatLayoutDto;
import com.cinebook.theatre.TheatreDtos.SeatInput;
import com.cinebook.theatre.TheatreDtos.SeatRowDto;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PhysicalSeatService {

    private static final short SWAP_ROW_OFFSET = 10000;

    private final PhysicalSeatRepository physicalSeatRepository;
    private final ScreenService screenService;
    private final TheatreService theatreService;
    private final TheatreAccessPolicy theatreAccessPolicy;
    private final Clock clock;

    public PhysicalSeatService(
            PhysicalSeatRepository physicalSeatRepository,
            ScreenService screenService,
            TheatreService theatreService,
            TheatreAccessPolicy theatreAccessPolicy,
            Clock clock
    ) {
        this.physicalSeatRepository = physicalSeatRepository;
        this.screenService = screenService;
        this.theatreService = theatreService;
        this.theatreAccessPolicy = theatreAccessPolicy;
        this.clock = clock;
    }

    @Transactional
    public ScreenSeatLayoutDto createSeats(UUID callerId, UUID screenId, BulkSeatsRequest request) {
        Screen screen = screenService.requireExistingScreen(screenId);
        theatreService.requireManagerAccess(callerId, screen.getTheatre().getId());

        List<PhysicalSeat> existing = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        validateBoundsAndUniqueness(screen, request.seats(), existing);

        Instant now = Instant.now(clock);
        List<PhysicalSeat> toSave = request.seats().stream()
                .map(input -> new PhysicalSeat(
                        UUID.randomUUID(),
                        screen,
                        normalizeRow(input.rowLabel()),
                        input.seatNumber(),
                        resolveDisplayLabel(input),
                        input.category(),
                        input.status() == null ? PhysicalSeatStatus.ACTIVE : input.status(),
                        input.gridRow(),
                        input.gridCol(),
                        now
                ))
                .toList();
        physicalSeatRepository.saveAllAndFlush(toSave);

        List<PhysicalSeat> allSeats = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        return buildLayout(screen, allSeats);
    }

    @Transactional(readOnly = true)
    public ScreenSeatLayoutDto getSeatLayout(UUID callerId, UUID screenId) {
        Screen screen = screenService.requireExistingScreen(screenId);
        boolean canManage = callerId != null
                && theatreAccessPolicy.canManageTheatre(callerId, screen.getTheatre().getId());
        if (!canManage && (screen.getTheatre().getStatus() != TheatreStatus.ACTIVE
                || screen.getStatus() != ScreenStatus.ACTIVE)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Screen not found.");
        }
        List<PhysicalSeat> seats = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        return buildLayout(screen, seats);
    }

    /**
     * Identity-preserving layout update: matches existing seats by {@code id} (preferred)
     * or {@code (rowLabel, seatNumber)}, rejects silent deletion, and stages updates
     * safely when positions/labels are swapped within unique constraints.
     */
    @Transactional
    public ScreenSeatLayoutDto updateLayout(UUID callerId, UUID screenId, BulkSeatsRequest request) {
        Screen screen = screenService.requireExistingScreen(screenId);
        theatreService.requireManagerAccess(callerId, screen.getTheatre().getId());

        List<PhysicalSeat> existing = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        Map<UUID, PhysicalSeat> byId = existing.stream()
                .collect(Collectors.toMap(PhysicalSeat::getId, Function.identity()));
        Map<String, PhysicalSeat> byRowNum = existing.stream()
                .collect(Collectors.toMap(s -> rowNumKey(s.getRowLabel(), s.getSeatNumber()), Function.identity()));

        // Validate payload internal uniqueness and grid bounds against screen dimensions.
        validateBoundsAndUniqueness(screen, request.seats(), List.of());

        Set<UUID> matchedIds = new HashSet<>();
        List<ResolvedSeatUpdate> resolved = new ArrayList<>();
        for (SeatInput input : request.seats()) {
            String row = normalizeRow(input.rowLabel());
            String display = resolveDisplayLabel(input);
            PhysicalSeat match = null;
            if (input.id() != null) {
                match = byId.get(input.id());
                if (match == null) {
                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Seat id does not belong to this screen: " + input.id());
                }
            } else {
                match = byRowNum.get(rowNumKey(row, input.seatNumber()));
            }
            if (match != null) {
                if (!matchedIds.add(match.getId())) {
                    throw new ApiException(ApiErrorCode.DUPLICATE_SEAT, "Duplicate reference to seat: " + match.getDisplayLabel());
                }
            }
            resolved.add(new ResolvedSeatUpdate(match, input, row, display));
        }

        if (matchedIds.size() < existing.size()) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Existing physical seats cannot be removed via layout update. Block or mark seats for maintenance instead."
            );
        }

        Instant now = Instant.now(clock);

        // Stage existing seats to non-colliding temporary coordinates/labels to permit safe swaps.
        int stageIndex = 0;
        List<PhysicalSeat> toStage = new ArrayList<>();
        for (ResolvedSeatUpdate item : resolved) {
            if (item.existing() != null) {
                PhysicalSeat s = item.existing();
                String tempToken = "T" + stageIndex;
                s.updateLayout(
                        tempToken,
                        (short) (30000 + stageIndex),
                        tempToken,
                        item.input().category(),
                        item.input().status() == null ? s.getStatus() : item.input().status(),
                        (short) (SWAP_ROW_OFFSET + stageIndex / 60),
                        (short) (stageIndex % 60),
                        now
                );
                toStage.add(s);
                stageIndex++;
            }
        }
        if (!toStage.isEmpty()) {
            physicalSeatRepository.saveAllAndFlush(toStage);
        }

        List<PhysicalSeat> finalSave = new ArrayList<>();
        for (ResolvedSeatUpdate item : resolved) {
            SeatInput in = item.input();
            if (item.existing() != null) {
                PhysicalSeat s = item.existing();
                s.updateLayout(
                        item.rowLabel(),
                        in.seatNumber(),
                        item.displayLabel(),
                        in.category(),
                        in.status() == null ? s.getStatus() : in.status(),
                        in.gridRow(),
                        in.gridCol(),
                        now
                );
                finalSave.add(s);
            } else {
                finalSave.add(new PhysicalSeat(
                        UUID.randomUUID(),
                        screen,
                        item.rowLabel(),
                        in.seatNumber(),
                        item.displayLabel(),
                        in.category(),
                        in.status() == null ? PhysicalSeatStatus.ACTIVE : in.status(),
                        in.gridRow(),
                        in.gridCol(),
                        now
                ));
            }
        }
        physicalSeatRepository.saveAllAndFlush(finalSave);

        List<PhysicalSeat> allSeats = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        return buildLayout(screen, allSeats);
    }

    @Transactional
    public PhysicalSeatDto updateSeatStatus(UUID callerId, UUID seatId, PhysicalSeatStatus status) {
        PhysicalSeat seat = physicalSeatRepository.findWithScreenAndTheatreById(seatId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Seat not found."));
        theatreService.requireManagerAccess(callerId, seat.getScreen().getTheatre().getId());
        seat.updateStatus(status, Instant.now(clock));
        return PhysicalSeatDto.from(seat);
    }

    private void validateBoundsAndUniqueness(Screen screen, List<SeatInput> inputs, List<PhysicalSeat> existing) {
        Set<String> seenRowNum = new HashSet<>();
        Set<String> seenDisplay = new HashSet<>();
        Set<String> seenPosition = new HashSet<>();

        for (PhysicalSeat s : existing) {
            seenRowNum.add(rowNumKey(s.getRowLabel(), s.getSeatNumber()));
            seenDisplay.add(s.getDisplayLabel().toUpperCase(Locale.ROOT));
            seenPosition.add(posKey(s.getGridRow(), s.getGridCol()));
        }

        for (SeatInput input : inputs) {
            if (input.gridRow() >= screen.getTotalRows() || input.gridCol() >= screen.getTotalCols()) {
                throw new ApiException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Seat position (" + input.gridRow() + "," + input.gridCol() + ") exceeds screen grid ("
                                + screen.getTotalRows() + "x" + screen.getTotalCols() + ")."
                );
            }
            String row = normalizeRow(input.rowLabel());
            String display = resolveDisplayLabel(input).toUpperCase(Locale.ROOT);
            String rnKey = rowNumKey(row, input.seatNumber());
            String pKey = posKey(input.gridRow(), input.gridCol());

            if (!seenRowNum.add(rnKey)) {
                throw new ApiException(ApiErrorCode.DUPLICATE_SEAT, "Duplicate row/seat combination: " + row + input.seatNumber());
            }
            if (!seenDisplay.add(display)) {
                throw new ApiException(ApiErrorCode.DUPLICATE_SEAT, "Duplicate display label: " + display);
            }
            if (!seenPosition.add(pKey)) {
                throw new ApiException(ApiErrorCode.DUPLICATE_SEAT, "Duplicate grid position: (" + input.gridRow() + "," + input.gridCol() + ")");
            }
        }
    }

    private ScreenSeatLayoutDto buildLayout(Screen screen, List<PhysicalSeat> seats) {
        List<PhysicalSeatDto> flat = seats.stream()
                .map(PhysicalSeatDto::from)
                .toList();

        Map<Short, List<PhysicalSeatDto>> grouped = new TreeMap<>();
        Map<String, Long> categoryCounts = new LinkedHashMap<>();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (SeatCategory c : SeatCategory.values()) categoryCounts.put(c.name(), 0L);
        for (PhysicalSeatStatus s : PhysicalSeatStatus.values()) statusCounts.put(s.name(), 0L);

        for (PhysicalSeatDto dto : flat) {
            grouped.computeIfAbsent(dto.gridRow(), k -> new ArrayList<>()).add(dto);
            categoryCounts.merge(dto.category().name(), 1L, Long::sum);
            statusCounts.merge(dto.status().name(), 1L, Long::sum);
        }

        List<SeatRowDto> rows = grouped.entrySet().stream()
                .map(entry -> {
                    List<PhysicalSeatDto> rowSeats = entry.getValue().stream()
                            .sorted(Comparator.comparingInt(PhysicalSeatDto::gridCol))
                            .toList();
                    return new SeatRowDto(entry.getKey(), rowSeats.get(0).rowLabel(), rowSeats);
                })
                .toList();

        return new ScreenSeatLayoutDto(
                screen.getId(),
                screen.getTheatre().getId(),
                screen.getTheatre().getName(),
                screen.getName(),
                screen.getScreenType(),
                screen.getTotalRows(),
                screen.getTotalCols(),
                screen.getStatus(),
                flat.size(),
                categoryCounts,
                statusCounts,
                rows,
                flat,
                true // Phase 3B physical layout is informational only (no show availability yet)
        );
    }

    private String normalizeRow(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private String resolveDisplayLabel(SeatInput input) {
        if (input.displayLabel() != null && !input.displayLabel().isBlank()) {
            return input.displayLabel().trim().toUpperCase(Locale.ROOT);
        }
        return normalizeRow(input.rowLabel()) + input.seatNumber();
    }

    private String rowNumKey(String rowLabel, short seatNumber) {
        return rowLabel.toUpperCase(Locale.ROOT) + ":" + seatNumber;
    }

    private String posKey(short gridRow, short gridCol) {
        return gridRow + ":" + gridCol;
    }

    private record ResolvedSeatUpdate(
            PhysicalSeat existing,
            SeatInput input,
            String rowLabel,
            String displayLabel
    ) {
    }
}
