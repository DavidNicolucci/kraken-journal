package dev.kraken.journal.notizie;

import java.io.UncheckedIOException;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.kraken.journal.notizie.dto.Riassunto;
import dev.kraken.journal.notizie.dto.RispostaNotizie;

@RestController
@RequestMapping("/api/notizie")
public class NotizieController {

    private final ServizioNotizie servizio;
    private final LettoreRiassunto riassunto;

    public NotizieController(ServizioNotizie servizio, LettoreRiassunto riassunto) {
        this.servizio = servizio;
        this.riassunto = riassunto;
    }

    @GetMapping
    public RispostaNotizie notizie() {
        return servizio.notizie();
    }

    @GetMapping("/riassunto")
    public Riassunto riassunto() {
        return riassunto.leggi();
    }

    @ExceptionHandler(UncheckedIOException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, String> fileIlleggibile(UncheckedIOException e) {
        return Map.of("errore", e.getMessage());
    }
}
