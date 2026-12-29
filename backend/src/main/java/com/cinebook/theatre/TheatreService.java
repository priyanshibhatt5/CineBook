package com.cinebook.theatre;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.shared.web.PageResponse;
import com.cinebook.theatre.TheatreDtos.CreateTheatreRequest;
import com.cinebook.theatre.TheatreDtos.TheatreDetailDto;
import com.cinebook.theatre.TheatreDtos.TheatreSummaryDto;
import com.cinebook.theatre.TheatreDtos.UpdateTheatreRequest;
import com.cinebook.user.RoleName;
import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import com.cinebook.user.UserStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TheatreService {

    private static final int MAX_PAGE_SIZE = 50;

    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final UserRepository userRepository;
    private final TheatreAccessPolicy theatreAccessPolicy;
    private final Clock clock;

    public TheatreService(
            TheatreRepository theatreRepository,
            ScreenRepository screenRepository,
            UserRepository userRepository,
            TheatreAccessPolicy theatreAccessPolicy,
            Clock clock
    ) {
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.userRepository = userRepository;
        this.theatreAccessPolicy = theatreAccessPolicy;
        this.clock = clock;
    }

    @Transactional
    public TheatreDetailDto createTheatre(UUID callerId, CreateTheatreRequest request) {
        User caller = requireActiveUser(callerId);
        boolean isAdmin = DefaultTheatreAccessPolicy.hasRole(caller, RoleName.ADMIN);
        boolean isOwner = DefaultTheatreAccessPolicy.hasRole(caller, RoleName.THEATRE_OWNER);
        if (!isAdmin && !isOwner) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "Only ADMIN or THEATRE_OWNER can create theatres.");
        }

        // Never trust frontend ownerUserId from THEATRE_OWNER callers; always bind to caller.
        User assignedOwner = isAdmin && request.ownerUserId() != null
                ? requireEligibleOwner(request.ownerUserId())
                : caller;

        String country = (request.country() == null || request.country().isBlank()) ? "India" : request.country().trim();
        Instant now = Instant.now(clock);
        Theatre theatre = new Theatre(
                UUID.randomUUID(),
                request.name().trim(),
                blankToNull(request.description()),
                request.address().trim(),
                request.city().trim(),
                request.state().trim(),
                country,
                request.postalCode().trim(),
                request.latitude(),
                request.longitude(),
                blankToNull(request.contactEmail()),
                blankToNull(request.contactPhone()),
                TheatreStatus.ACTIVE,
                assignedOwner,
                now
        );
        Theatre saved = theatreRepository.save(theatre);
        return TheatreDetailDto.from(saved, 0L, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<TheatreSummaryDto> listTheatres(
            UUID callerId,
            String city,
            String query,
            TheatreStatus statusFilter,
            int page,
            int size
    ) {
        User caller = callerId == null ? null : userRepository.findById(callerId).orElse(null);
        boolean isAdmin = caller != null && DefaultTheatreAccessPolicy.hasRole(caller, RoleName.ADMIN);
        boolean isOwner = caller != null && !isAdmin && DefaultTheatreAccessPolicy.hasRole(caller, RoleName.THEATRE_OWNER);

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "name"));

        Specification<Theatre> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (isAdmin) {
                if (statusFilter != null) {
                    predicates.add(cb.equal(root.get("status"), statusFilter));
                }
            } else if (isOwner) {
                predicates.add(cb.equal(root.get("owner").get("id"), callerId));
                if (statusFilter != null) {
                    predicates.add(cb.equal(root.get("status"), statusFilter));
                }
            } else {
                // Public / CUSTOMER / STAFF see only ACTIVE theatres.
                predicates.add(cb.equal(root.get("status"), TheatreStatus.ACTIVE));
            }

            if (city != null && !city.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("city")), city.trim().toLowerCase(Locale.ROOT)));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("name")), pattern));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Theatre> paged = theatreRepository.findAll(spec, pageable);
        if (paged.isEmpty()) {
            return PageResponse.of(paged, List.of());
        }

        List<UUID> ids = paged.getContent().stream().map(Theatre::getId).toList();
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : screenRepository.countScreensByTheatreIds(ids)) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        boolean includeOwner = isAdmin || isOwner;
        List<TheatreSummaryDto> items = paged.getContent().stream()
                .map(t -> TheatreSummaryDto.from(t, counts.getOrDefault(t.getId(), 0L), includeOwner))
                .toList();
        return PageResponse.of(paged, items);
    }

    @Transactional(readOnly = true)
    public TheatreDetailDto getTheatre(UUID callerId, UUID theatreId) {
        Theatre theatre = theatreRepository.findWithOwnerById(theatreId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found."));

        boolean canManage = callerId != null && theatreAccessPolicy.canManageTheatre(callerId, theatreId);
        if (!canManage && theatre.getStatus() != TheatreStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found.");
        }
        long screenCount = screenRepository.countScreensByTheatreIds(List.of(theatreId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return TheatreDetailDto.from(theatre, screenCount, canManage);
    }

    @Transactional
    public TheatreDetailDto updateTheatre(UUID callerId, UUID theatreId, UpdateTheatreRequest request) {
        User caller = requireActiveUser(callerId);
        Theatre theatre = requireExistingTheatre(theatreId);
        requireManagerAccess(callerId, theatreId);

        boolean isAdmin = DefaultTheatreAccessPolicy.hasRole(caller, RoleName.ADMIN);
        if (isAdmin && request.ownerUserId() != null) {
            theatre.assignOwner(requireEligibleOwner(request.ownerUserId()), Instant.now(clock));
        }

        theatre.updateDetails(
                request.name().trim(),
                blankToNull(request.description()),
                request.address().trim(),
                request.city().trim(),
                request.state().trim(),
                request.country().trim(),
                request.postalCode().trim(),
                request.latitude(),
                request.longitude(),
                blankToNull(request.contactEmail()),
                blankToNull(request.contactPhone()),
                Instant.now(clock)
        );
        long screenCount = screenRepository.countScreensByTheatreIds(List.of(theatreId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return TheatreDetailDto.from(theatre, screenCount, true);
    }

    @Transactional
    public TheatreDetailDto updateTheatreStatus(UUID callerId, UUID theatreId, TheatreStatus newStatus) {
        User caller = requireActiveUser(callerId);
        Theatre theatre = requireExistingTheatre(theatreId);
        requireManagerAccess(callerId, theatreId);

        boolean isAdmin = DefaultTheatreAccessPolicy.hasRole(caller, RoleName.ADMIN);
        if (!isAdmin) {
            if (newStatus == TheatreStatus.SUSPENDED) {
                throw new ApiException(ApiErrorCode.ACCESS_DENIED, "Only ADMIN can suspend a theatre.");
            }
            if (theatre.getStatus() == TheatreStatus.SUSPENDED) {
                throw new ApiException(
                        ApiErrorCode.INVALID_STATE_TRANSITION,
                        "A suspended theatre can only be reactivated by ADMIN."
                );
            }
        }

        theatre.updateStatus(newStatus, Instant.now(clock));
        long screenCount = screenRepository.countScreensByTheatreIds(List.of(theatreId)).stream()
                .findFirst()
                .map(r -> (Long) r[1])
                .orElse(0L);
        return TheatreDetailDto.from(theatre, screenCount, true);
    }

    public Theatre requireExistingTheatre(UUID theatreId) {
        return theatreRepository.findWithOwnerById(theatreId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Theatre not found."));
    }

    public void requireManagerAccess(UUID callerId, UUID theatreId) {
        if (!theatreAccessPolicy.canManageTheatre(callerId, theatreId)) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "You do not have permission to manage this theatre.");
        }
    }

    private User requireActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "User not found."));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "User account is not active.");
        }
        return user;
    }

    private User requireEligibleOwner(UUID ownerUserId) {
        User owner = requireActiveUser(ownerUserId);
        if (!DefaultTheatreAccessPolicy.hasRole(owner, RoleName.THEATRE_OWNER)
                && !DefaultTheatreAccessPolicy.hasRole(owner, RoleName.ADMIN)) {
            throw new ApiException(
                    ApiErrorCode.INVALID_REQUEST,
                    "Assigned owner must have THEATRE_OWNER or ADMIN role."
            );
        }
        return owner;
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
