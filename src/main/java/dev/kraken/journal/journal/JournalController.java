package dev.kraken.journal.journal;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.kraken.journal.journal.dto.JournalResponse;
import dev.kraken.journal.kraken.KrakenApiException;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@RequestMapping("/api/journal")
public class JournalController {

    private final TradingJournalService service;

    public JournalController(TradingJournalService service) {
        this.service = service;
    }

    @GetMapping
    public JournalResponse journal(
            @RequestParam(defaultValue = "30") @Min(1) @Max(365) int days) {
        return service.buildJournal(days);
    }

    @ExceptionHandler(KrakenApiException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> krakenNonRisponde(KrakenApiException e) {
        return Map.of("errore", e.temporanea() ? "Kraken è occupato: riprova fra un minuto." : e.getMessage());
    }
}
