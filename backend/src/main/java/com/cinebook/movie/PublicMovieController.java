package com.cinebook.movie;

import com.cinebook.movie.MovieDtos.GenreDto;
import com.cinebook.movie.MovieDtos.MovieDetailDto;
import com.cinebook.movie.MovieDtos.MovieSummaryDto;
import com.cinebook.shared.web.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PublicMovieController {

    private final MovieService movieService;
    private final GenreService genreService;

    public PublicMovieController(MovieService movieService, GenreService genreService) {
        this.movieService = movieService;
        this.genreService = genreService;
    }

    @GetMapping("/movies")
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
        return movieService.searchPublicMovies(q, genre, language, status, sort, direction, page, size);
    }

    @GetMapping("/movies/{id}")
    public MovieDetailDto getMovie(@PathVariable UUID id) {
        return movieService.getPublicMovie(id);
    }

    @GetMapping("/genres")
    public List<GenreDto> listGenres() {
        return genreService.listAllGenres();
    }
}
