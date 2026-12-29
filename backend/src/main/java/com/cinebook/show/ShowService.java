package com.cinebook.show;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.movie.Movie;
import com.cinebook.movie.MovieRepository;
import com.cinebook.movie.MovieStatus;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.shared.web.PageResponse;
import com.cinebook.show.ShowDtos.CategorySeatSummaryDto;
import com.cinebook.show.ShowDtos.CreateShowRequest;
import com.cinebook.show.ShowDtos.ShowDto;
import com.cinebook.show.ShowDtos.ShowMetrics;
import com.cinebook.show.ShowDtos.ShowSeatDto;
import com.cinebook.show.ShowDtos.ShowSeatMapDto;
import com.cinebook.show.ShowDtos.ShowSeatSummaryDto;
import com.cinebook.show.ShowDtos.UpdateShowPricingRequest;
import com.cinebook.show.ShowDtos.UpdateShowPricingResponse;
import com.cinebook.show.ShowDtos.UpdateShowRequest;
import com.cinebook.theatre.PhysicalSeat;
import com.cinebook.theatre.PhysicalSeatRepository;
import com.cinebook.theatre.PhysicalSeatStatus;
import com.cinebook.theatre.Screen;
import com.cinebook.theatre.ScreenRepository;
import com.cinebook.theatre.ScreenStatus;
import com.cinebook.theatre.SeatCategory;
import com.cinebook.theatre.Theatre;
import com.cinebook.theatre.TheatreRepository;
import com.cinebook.theatre.TheatreStatus;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShowService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final String EXCLUDE_CONSTRAINT_NAME = "excl_shows_no_overlap";
    private static final String PG_EXCLUSION_SQL_STATE = "23P01";

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final MovieRepository movieRepository;
    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final PhysicalSeatRepository physicalSeatRepository;
    private final TheatreAccessPolicy theatreAccessPolicy;
    private final ShowProperties showProperties;
    private final Clock clock;

    public ShowService(
            ShowRepository showRepository,
            ShowSeatRepository showSeatRepository,
            MovieRepository movieRepository,
            TheatreRepository theatreRepository,
            ScreenRepository screenRepository,
            PhysicalSeatRepository physicalSeatRepository,
            TheatreAccessPolicy theatreAccessPolicy,
            ShowProperties showProperties,
            Clock clock
    ) {
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.movieRepository = movieRepository;
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.physicalSeatRepository = physicalSeatRepository;
        this.theatreAccessPolicy = theatreAccessPolicy;
        this.showProperties = showProperties;
        this.clock = clock;
    }

    @Transactional
    public ShowDto createShow(UUID callerId, UUID theatreId, CreateShowRequest request) {
        Theatre theatre = theatreRepository.findWithOwnerById(theatreId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found."));
        requireManagerAccess(callerId, theatreId);

        if (theatre.getStatus() != TheatreStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.INVALID_STATE_TRANSITION, "Cannot schedule shows for an inactive or suspended theatre.");
        }

        Screen screen = screenRepository.findWithTheatreById(request.screenId())
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Screen not found."));
        if (!screen.getTheatre().getId().equals(theatreId)) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, "Selected screen does not belong to this theatre.");
        }
        if (screen.getStatus() != ScreenStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.INVALID_STATE_TRANSITION, "Cannot schedule shows on an inactive or maintenance screen.");
        }

        Movie movie = movieRepository.findById(request.movieId())
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));
        if (movie.getStatus() != MovieStatus.PUBLISHED) {
            throw new ApiException(ApiErrorCode.INVALID_STATE_TRANSITION, "Only PUBLISHED movies can be scheduled for shows.");
        }

        Instant now = Instant.now(clock);
        validateScheduleTimes(request.startTime(), request.endTime(), movie, now, true);

        Instant bookingCloseAt = request.bookingCloseAt() != null
                ? request.bookingCloseAt()
                : defaultBookingCloseAt(request.startTime(), now);
        Instant bookingOpenAt = request.bookingOpenAt() != null
                ? request.bookingOpenAt()
                : defaultBookingOpenAt(request.startTime(), bookingCloseAt, now);
        validateBookingWindow(bookingOpenAt, bookingCloseAt, request.startTime());

        if (showRepository.existsOverlappingShow(screen.getId(), request.startTime(), request.endTime(), null)) {
            throw new ApiException(
                    ApiErrorCode.SHOW_OVERLAP,
                    "Show time overlaps an existing active show on screen '" + screen.getName() + "'."
            );
        }

        String currency = resolveCurrency(request.currency());
        Map<SeatCategory, BigDecimal> resolvedPrices = resolveCategoryPrices(request.categoryPrices(), true);

        Show show = new Show(
                UUID.randomUUID(),
                movie,
                screen,
                request.startTime(),
                request.endTime(),
                bookingOpenAt,
                bookingCloseAt,
                currency,
                ShowStatus.SCHEDULED,
                now
        );

        try {
            show = showRepository.saveAndFlush(show);
        } catch (DataIntegrityViolationException ex) {
            if (isOverlapConstraintViolation(ex)) {
                throw new ApiException(
                        ApiErrorCode.SHOW_OVERLAP,
                        "Show time overlaps an existing active show on screen '" + screen.getName() + "'."
                );
            }
            throw ex;
        }

        ShowMetrics metrics = generateShowSeatInventory(show, screen.getId(), resolvedPrices, currency, now);
        return ShowDto.from(show, metrics);
    }

    @Transactional
    public ShowDto updateShow(UUID callerId, UUID showId, UpdateShowRequest request) {
        Show show = requireShowWithDetails(showId);
        requireManagerAccess(callerId, show.getScreen().getTheatre().getId());

        if (show.getStatus() == ShowStatus.COMPLETED || show.getStatus() == ShowStatus.CANCELLED) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot edit a " + show.getStatus() + " show."
            );
        }

        Instant now = Instant.now(clock);
        if (!show.getStartTime().isAfter(now)) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot modify show schedule once the show has started."
            );
        }

        validateScheduleTimes(request.startTime(), request.endTime(), show.getMovie(), now, true);
        validateBookingWindow(request.bookingOpenAt(), request.bookingCloseAt(), request.startTime());

        if (showRepository.existsOverlappingShow(
                show.getScreen().getId(), request.startTime(), request.endTime(), show.getId())) {
            throw new ApiException(
                    ApiErrorCode.SHOW_OVERLAP,
                    "Updated show time overlaps an existing active show on this screen."
            );
        }

        show.updateSchedule(request.startTime(), request.endTime(), request.bookingOpenAt(), request.bookingCloseAt(), now);
        try {
            showRepository.saveAndFlush(show);
        } catch (DataIntegrityViolationException ex) {
            if (isOverlapConstraintViolation(ex)) {
                throw new ApiException(
                        ApiErrorCode.SHOW_OVERLAP,
                        "Updated show time overlaps an existing active show on this screen."
                );
            }
            throw ex;
        }

        ShowMetrics metrics = fetchMetricsMap(List.of(show.getId())).getOrDefault(show.getId(), ShowMetrics.EMPTY);
        return ShowDto.from(show, metrics);
    }

    @Transactional
    public ShowDto updateShowStatus(UUID callerId, UUID showId, ShowStatus targetStatus) {
        Show show = requireShowWithDetails(showId);
        requireManagerAccess(callerId, show.getScreen().getTheatre().getId());

        if (!show.getStatus().canTransitionTo(targetStatus)) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot transition show from " + show.getStatus() + " to " + targetStatus + "."
            );
        }

        if (targetStatus == ShowStatus.PUBLISHED) {
            if (show.getScreen().getTheatre().getStatus() != TheatreStatus.ACTIVE
                    || show.getScreen().getStatus() != ScreenStatus.ACTIVE) {
                throw new ApiException(
                        ApiErrorCode.INVALID_STATE_TRANSITION,
                        "Cannot publish a show while its theatre or screen is inactive or under maintenance."
                );
            }
            if (show.getMovie().getStatus() != MovieStatus.PUBLISHED) {
                throw new ApiException(
                        ApiErrorCode.INVALID_STATE_TRANSITION,
                        "Cannot publish a show whose movie is not PUBLISHED."
                );
            }
            long totalSeats = showSeatRepository.countByShowId(showId);
            long availableSeats = showSeatRepository.countByShowIdAndStatus(showId, ShowSeatStatus.AVAILABLE);
            if (totalSeats == 0 || availableSeats == 0) {
                throw new ApiException(
                        ApiErrorCode.INVALID_STATE_TRANSITION,
                        "Cannot publish a show with no available seats in inventory."
                );
            }
        }

        show.updateStatus(targetStatus, Instant.now(clock));
        showRepository.saveAndFlush(show);

        ShowMetrics metrics = fetchMetricsMap(List.of(show.getId())).getOrDefault(show.getId(), ShowMetrics.EMPTY);
        return ShowDto.from(show, metrics);
    }

    @Transactional
    public UpdateShowPricingResponse updateShowPricing(UUID callerId, UUID showId, UpdateShowPricingRequest request) {
        Show show = requireShowWithDetails(showId);
        requireManagerAccess(callerId, show.getScreen().getTheatre().getId());

        if (show.getStatus() == ShowStatus.CANCELLED || show.getStatus() == ShowStatus.COMPLETED) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot update pricing for a " + show.getStatus() + " show."
            );
        }
        Instant now = Instant.now(clock);
        if (!show.getStartTime().isAfter(now)) {
            throw new ApiException(
                    ApiErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot update pricing once the show has started."
            );
        }

        Map<SeatCategory, BigDecimal> validated = resolveCategoryPrices(request.categoryPrices(), false);
        int updated = 0;
        for (Map.Entry<SeatCategory, BigDecimal> entry : validated.entrySet()) {
            updated += showSeatRepository.updatePriceForAvailableSeats(showId, entry.getKey(), entry.getValue(), now);
        }
        ShowSeatSummaryDto summary = buildSeatSummary(show);
        return new UpdateShowPricingResponse(showId, show.getCurrency(), updated, summary);
    }

    @Transactional(readOnly = true)
    public ShowDto getShow(UUID callerId, UUID showId) {
        Show show = requireShowWithDetails(showId);
        boolean canManage = callerId != null
                && theatreAccessPolicy.canManageTheatre(callerId, show.getScreen().getTheatre().getId());
        if (!canManage && !isPubliclyVisible(show)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Show not found.");
        }
        ShowMetrics metrics = fetchMetricsMap(List.of(showId)).getOrDefault(showId, ShowMetrics.EMPTY);
        return ShowDto.from(show, metrics);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShowDto> listTheatreShows(
            UUID callerId,
            UUID theatreId,
            LocalDate date,
            String zone,
            UUID movieId,
            ShowStatus statusFilter,
            int page,
            int size
    ) {
        Theatre theatre = theatreRepository.findById(theatreId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found."));
        boolean canManage = callerId != null && theatreAccessPolicy.canManageTheatre(callerId, theatreId);

        if (!canManage) {
            if (theatre.getStatus() != TheatreStatus.ACTIVE) {
                throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found.");
            }
            if (statusFilter != null && statusFilter != ShowStatus.PUBLISHED) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST, "Only PUBLISHED shows are publicly accessible.");
            }
        }

        ZoneId zoneId = resolveZone(zone);
        Instant[] bounds = dateBounds(date, zoneId);
        ShowStatus effectiveStatus = canManage ? statusFilter : ShowStatus.PUBLISHED;

        Specification<Show> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<Show, Screen> screenJoin = root.join("screen");
            predicates.add(cb.equal(screenJoin.get("theatre").get("id"), theatreId));
            if (!canManage) {
                predicates.add(cb.equal(screenJoin.get("status"), ScreenStatus.ACTIVE));
                predicates.add(cb.equal(root.join("movie").get("status"), MovieStatus.PUBLISHED));
            }
            if (effectiveStatus != null) {
                predicates.add(cb.equal(root.get("status"), effectiveStatus));
            }
            if (movieId != null) {
                predicates.add(cb.equal(root.get("movie").get("id"), movieId));
            }
            if (bounds != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startTime"), bounds[0]));
                predicates.add(cb.lessThan(root.get("startTime"), bounds[1]));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return executeShowPageQuery(spec, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShowDto> listMovieShows(
            UUID movieId,
            LocalDate date,
            String zone,
            String city,
            UUID theatreId,
            int page,
            int size
    ) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));
        if (movie.getStatus() != MovieStatus.PUBLISHED) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found.");
        }

        ZoneId zoneId = resolveZone(zone);
        Instant[] bounds = dateBounds(date, zoneId);

        Specification<Show> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<Show, Screen> screenJoin = root.join("screen");
            Join<Screen, Theatre> theatreJoin = screenJoin.join("theatre");

            predicates.add(cb.equal(root.get("movie").get("id"), movieId));
            predicates.add(cb.equal(root.get("status"), ShowStatus.PUBLISHED));
            predicates.add(cb.equal(theatreJoin.get("status"), TheatreStatus.ACTIVE));
            predicates.add(cb.equal(screenJoin.get("status"), ScreenStatus.ACTIVE));

            if (theatreId != null) {
                predicates.add(cb.equal(theatreJoin.get("id"), theatreId));
            }
            if (city != null && !city.isBlank()) {
                predicates.add(cb.equal(cb.lower(theatreJoin.get("city")), city.trim().toLowerCase(Locale.ROOT)));
            }
            if (bounds != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startTime"), bounds[0]));
                predicates.add(cb.lessThan(root.get("startTime"), bounds[1]));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return executeShowPageQuery(spec, page, size);
    }

    @Transactional(readOnly = true)
    public ShowSeatMapDto getShowSeats(UUID callerId, UUID showId) {
        Show show = requireShowWithDetails(showId);
        boolean canManage = callerId != null
                && theatreAccessPolicy.canManageTheatre(callerId, show.getScreen().getTheatre().getId());
        if (!canManage && !isPubliclyVisible(show)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Show not found.");
        }

        List<ShowSeat> showSeats = showSeatRepository.findByShowIdWithPhysicalSeat(showId);
        List<ShowSeatDto> seatDtos = showSeats.stream().map(ShowSeatDto::from).toList();

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        Map<String, Long> categoryCounts = new LinkedHashMap<>();
        for (ShowSeatStatus s : ShowSeatStatus.values()) statusCounts.put(s.name(), 0L);
        for (SeatCategory c : SeatCategory.values()) categoryCounts.put(c.name(), 0L);

        BigDecimal startingPrice = null;
        long availableCount = 0L;
        for (ShowSeat ss : showSeats) {
            statusCounts.merge(ss.getStatus().name(), 1L, Long::sum);
            categoryCounts.merge(ss.getCategorySnapshot().name(), 1L, Long::sum);
            if (ss.getStatus() == ShowSeatStatus.AVAILABLE) {
                availableCount++;
                if (startingPrice == null || ss.getPrice().compareTo(startingPrice) < 0) {
                    startingPrice = ss.getPrice();
                }
            }
        }

        Screen screen = show.getScreen();
        return new ShowSeatMapDto(
                show.getId(),
                screen.getId(),
                screen.getName(),
                screen.getScreenType(),
                screen.getTotalRows(),
                screen.getTotalCols(),
                show.getCurrency(),
                show.getStatus(),
                seatDtos.size(),
                availableCount,
                startingPrice,
                statusCounts,
                categoryCounts,
                seatDtos,
                false // Phase 3C: booking & seat locking are not enabled yet
        );
    }

    @Transactional(readOnly = true)
    public ShowSeatSummaryDto getShowSeatSummary(UUID callerId, UUID showId) {
        Show show = requireShowWithDetails(showId);
        boolean canManage = callerId != null
                && theatreAccessPolicy.canManageTheatre(callerId, show.getScreen().getTheatre().getId());
        if (!canManage && !isPubliclyVisible(show)) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Show not found.");
        }
        return buildSeatSummary(show);
    }

    private ShowMetrics generateShowSeatInventory(
            Show show,
            UUID screenId,
            Map<SeatCategory, BigDecimal> categoryPrices,
            String currency,
            Instant now
    ) {
        List<PhysicalSeat> physicalSeats = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId);
        if (physicalSeats.isEmpty()) {
            return ShowMetrics.EMPTY;
        }

        List<ShowSeat> inventory = new ArrayList<>(physicalSeats.size());
        long availableCount = 0L;
        BigDecimal startingPrice = null;

        for (PhysicalSeat ps : physicalSeats) {
            ShowSeatStatus initialStatus = mapPhysicalStatus(ps.getStatus());
            BigDecimal price = categoryPrices.get(ps.getCategory());
            if (price == null || price.signum() < 0) {
                throw new ApiException(
                        ApiErrorCode.VALIDATION_FAILED,
                        "Valid non-negative price is required for category " + ps.getCategory() + "."
                );
            }
            inventory.add(new ShowSeat(
                    UUID.randomUUID(),
                    show,
                    ps,
                    ps.getCategory(),
                    price,
                    currency,
                    initialStatus,
                    now
            ));
            if (initialStatus == ShowSeatStatus.AVAILABLE) {
                availableCount++;
                if (startingPrice == null || price.compareTo(startingPrice) < 0) {
                    startingPrice = price;
                }
            }
        }

        showSeatRepository.saveAllAndFlush(inventory);
        return new ShowMetrics(inventory.size(), availableCount, startingPrice);
    }

    private ShowSeatSummaryDto buildSeatSummary(Show show) {
        List<Object[]> rows = showSeatRepository.summarizeByShowId(show.getId());
        Map<SeatCategory, long[]> counts = new EnumMap<>(SeatCategory.class);
        Map<SeatCategory, BigDecimal> minPrices = new EnumMap<>(SeatCategory.class);
        Map<SeatCategory, BigDecimal> maxPrices = new EnumMap<>(SeatCategory.class);

        long totalAll = 0L;
        long availAll = 0L;
        long blockedAll = 0L;
        long maintAll = 0L;
        BigDecimal startingPrice = null;

        for (Object[] row : rows) {
            SeatCategory cat = (SeatCategory) row[0];
            ShowSeatStatus status = (ShowSeatStatus) row[1];
            long cnt = ((Number) row[2]).longValue();
            BigDecimal minP = (BigDecimal) row[3];
            BigDecimal maxP = (BigDecimal) row[4];

            long[] bucket = counts.computeIfAbsent(cat, k -> new long[3]);
            switch (status) {
                case AVAILABLE -> {
                    bucket[0] += cnt;
                    availAll += cnt;
                    if (minP != null && (startingPrice == null || minP.compareTo(startingPrice) < 0)) {
                        startingPrice = minP;
                    }
                }
                case BLOCKED -> {
                    bucket[1] += cnt;
                    blockedAll += cnt;
                }
                case MAINTENANCE -> {
                    bucket[2] += cnt;
                    maintAll += cnt;
                }
            }
            totalAll += cnt;
            if (minP != null) {
                minPrices.merge(cat, minP, (a, b) -> a.compareTo(b) <= 0 ? a : b);
            }
            if (maxP != null) {
                maxPrices.merge(cat, maxP, (a, b) -> a.compareTo(b) >= 0 ? a : b);
            }
        }

        List<CategorySeatSummaryDto> categories = new ArrayList<>();
        for (SeatCategory cat : SeatCategory.values()) {
            long[] bucket = counts.get(cat);
            if (bucket == null) continue;
            categories.add(new CategorySeatSummaryDto(
                    cat,
                    bucket[0] + bucket[1] + bucket[2],
                    bucket[0],
                    bucket[1],
                    bucket[2],
                    minPrices.get(cat),
                    maxPrices.get(cat)
            ));
        }

        return new ShowSeatSummaryDto(
                show.getId(),
                show.getStatus(),
                show.getCurrency(),
                totalAll,
                availAll,
                blockedAll,
                maintAll,
                startingPrice,
                categories
        );
    }

    private PageResponse<ShowDto> executeShowPageQuery(Specification<Show> spec, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "startTime"));

        Page<Show> paged = showRepository.findAll(spec, pageable);
        if (paged.isEmpty()) {
            return PageResponse.of(paged, List.of());
        }

        // Two-step fetch avoids N+1 queries and Hibernate in-memory pagination warnings.
        List<UUID> orderedIds = paged.getContent().stream().map(Show::getId).toList();
        Map<UUID, Show> byId = showRepository.findAllWithDetailsByIdIn(orderedIds).stream()
                .collect(Collectors.toMap(Show::getId, Function.identity()));
        Map<UUID, ShowMetrics> metricsMap = fetchMetricsMap(orderedIds);

        List<ShowDto> items = orderedIds.stream()
                .map(id -> ShowDto.from(byId.get(id), metricsMap.get(id)))
                .toList();
        return PageResponse.of(paged, items);
    }

    private Map<UUID, ShowMetrics> fetchMetricsMap(List<UUID> showIds) {
        if (showIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ShowMetrics> result = new HashMap<>();
        for (Object[] row : showSeatRepository.summarizeMetricsByShowIds(showIds)) {
            UUID showId = (UUID) row[0];
            long total = ((Number) row[1]).longValue();
            long available = ((Number) row[2]).longValue();
            BigDecimal startingPrice = (BigDecimal) row[3];
            result.put(showId, new ShowMetrics(total, available, startingPrice));
        }
        return result;
    }

    private void validateScheduleTimes(Instant startTime, Instant endTime, Movie movie, Instant now, boolean requireFuture) {
        if (requireFuture && !startTime.isAfter(now)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Show start time must be in the future.");
        }
        if (!endTime.isAfter(startTime)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Show end time must be after start time.");
        }
        long requiredMinutes = movie.getDurationMinutes() + showProperties.turnaroundBufferMinutes();
        long scheduledMinutes = Duration.between(startTime, endTime).toMinutes();
        if (scheduledMinutes < requiredMinutes) {
            throw new ApiException(
                    ApiErrorCode.VALIDATION_FAILED,
                    "Show duration (" + scheduledMinutes + " min) must be at least " + requiredMinutes
                            + " minutes (" + movie.getDurationMinutes() + " min movie + "
                            + showProperties.turnaroundBufferMinutes() + " min turnaround buffer)."
            );
        }
    }

    private void validateBookingWindow(Instant bookingOpenAt, Instant bookingCloseAt, Instant startTime) {
        if (!bookingCloseAt.isAfter(bookingOpenAt)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Booking close time must be after booking open time.");
        }
        if (bookingCloseAt.isAfter(startTime)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Booking close time cannot be after show start time.");
        }
    }

    private Instant defaultBookingCloseAt(Instant startTime, Instant now) {
        Instant candidate = startTime.minus(Duration.ofMinutes(showProperties.defaultBookingCloseMinutesBefore()));
        return candidate.isAfter(now) ? candidate : startTime;
    }

    private Instant defaultBookingOpenAt(Instant startTime, Instant bookingCloseAt, Instant now) {
        Instant candidate = startTime.minus(Duration.ofDays(showProperties.defaultBookingOpenDaysBefore()));
        Instant open = candidate.isBefore(now) ? now : candidate;
        if (!open.isBefore(bookingCloseAt)) {
            // Ensure a valid positive default window even for last-minute shows.
            open = bookingCloseAt.minus(Duration.ofMinutes(1));
        }
        return open;
    }

    private Map<SeatCategory, BigDecimal> resolveCategoryPrices(
            Map<SeatCategory, BigDecimal> provided,
            boolean fillDefaults
    ) {
        Map<SeatCategory, BigDecimal> result = new EnumMap<>(SeatCategory.class);
        if (fillDefaults) {
            for (SeatCategory category : SeatCategory.values()) {
                result.put(category, showProperties.defaultPriceFor(category));
            }
        }
        if (provided != null) {
            for (Map.Entry<SeatCategory, BigDecimal> entry : provided.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue().signum() < 0) {
                    throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Category prices must be non-negative.");
                }
                result.put(entry.getKey(), entry.getValue().setScale(2, RoundingMode.HALF_UP));
            }
        }
        return result;
    }

    private String resolveCurrency(String requested) {
        if (requested == null || requested.isBlank()) {
            return showProperties.defaultCurrency().toUpperCase(Locale.ROOT);
        }
        return requested.trim().toUpperCase(Locale.ROOT);
    }

    private ShowSeatStatus mapPhysicalStatus(PhysicalSeatStatus status) {
        return switch (status) {
            case ACTIVE -> ShowSeatStatus.AVAILABLE;
            case BLOCKED -> ShowSeatStatus.BLOCKED;
            case MAINTENANCE -> ShowSeatStatus.MAINTENANCE;
        };
    }

    private boolean isPubliclyVisible(Show show) {
        return show.getStatus() == ShowStatus.PUBLISHED
                && show.getMovie().getStatus() == MovieStatus.PUBLISHED
                && show.getScreen().getStatus() == ScreenStatus.ACTIVE
                && show.getScreen().getTheatre().getStatus() == TheatreStatus.ACTIVE;
    }

    private Show requireShowWithDetails(UUID showId) {
        return showRepository.findWithDetailsById(showId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Show not found."));
    }

    private void requireManagerAccess(UUID callerId, UUID theatreId) {
        if (!theatreAccessPolicy.canManageTheatre(callerId, theatreId)) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "You do not have permission to manage shows for this theatre.");
        }
    }

    private ZoneId resolveZone(String zone) {
        if (zone == null || zone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(zone.trim());
        } catch (DateTimeException ex) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Invalid timezone identifier: " + zone);
        }
    }

    private Instant[] dateBounds(LocalDate date, ZoneId zoneId) {
        if (date == null) {
            return null;
        }
        Instant start = date.atStartOfDay(zoneId).toInstant();
        Instant end = date.plusDays(1).atStartOfDay(zoneId).toInstant();
        return new Instant[]{start, end};
    }

    private boolean isOverlapConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlEx && PG_EXCLUSION_SQL_STATE.equals(sqlEx.getSQLState())) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.contains(EXCLUDE_CONSTRAINT_NAME)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
