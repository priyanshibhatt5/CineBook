package com.cinebook.movie;

import com.cinebook.movie.MovieDtos.CreateMovieRequest;
import com.cinebook.movie.MovieDtos.MovieDetailDto;
import com.cinebook.movie.MovieDtos.MovieSummaryDto;
import com.cinebook.movie.MovieDtos.UpdateMovieRequest;
import com.cinebook.movie.MovieDtos.UpdateMovieStatusRequest;
import com.cinebook.shared.web.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/v1/admin/movies")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMovieController {

    private final MovieService movieService;

    public AdminMovieController(MovieService movieService) {
        this.movieService = movieService;
    }

    @GetMapping
    public PageResponse<MovieSummaryDto> listMovies(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) MovieStatus status,
            @RequestParam(defaultValue = "releaseDate") String sort,
            @RequestParam(defaultValue = "desc") String direction,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        return movieService.searchAdminMovies(q, genre, language, status, sort, direction, page, size);
    }

    @GetMapping("/{id}")
    public MovieDetailDto getMovie(@PathVariable UUID id) {
        return movieService.getAdminMovie(id);
    }

    @PostMapping
    public ResponseEntity<MovieDetailDto> createMovie(@Valid @RequestBody CreateMovieRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(movieService.createMovie(request));
    }

    @PutMapping("/{id}")
    public MovieDetailDto updateMovie(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMovieRequest request
    ) {
        return movieService.updateMovie(id, request);
    }

    @PatchMapping("/{id}/status")
    public MovieDetailDto updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMovieStatusRequest request
    ) {
        return movieService.updateMovieStatus(id, request.status());
    }
}
