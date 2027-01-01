package dev.kraken.journal.notizie;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.kraken.journal.notizie.dto.RispostaNotizie;

@RestController
@RequestMapping("/api/notizie")
public class NotizieController {

    private final ServizioNotizie servizio;

    public NotizieController(ServizioNotizie servizio) {
        this.servizio = servizio;
    }

    @GetMapping
    public RispostaNotizie notizie() {
        return servizio.notizie();
    }
}
