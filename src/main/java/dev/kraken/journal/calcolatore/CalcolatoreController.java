package dev.kraken.journal.calcolatore;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.kraken.journal.calcolatore.dto.EsitoValutazione;
import dev.kraken.journal.calcolatore.dto.RichiestaValutazione;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.TipoOrdine;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/valutazione")
public class CalcolatoreController {

    private final ServizioCalcolatore servizio;
    private final ProprietaScansione proprieta;
    private final TariffeKraken tariffe;

    public CalcolatoreController(ServizioCalcolatore servizio, ProprietaScansione proprieta, TariffeKraken tariffe) {
        this.servizio = servizio;
        this.proprieta = proprieta;
        this.tariffe = tariffe;
    }

    /** Da cosa parte la pagina: capitale, rischio e tipo di ordine della scansione, commissioni di Kraken. */
    public record Predefiniti(double capitale, double rischioPercentuale, TipoOrdine tipoOrdine,
                              TariffeKraken.Tariffe tariffe) {
    }

    @GetMapping("/predefiniti")
    public Predefiniti predefiniti() {
        return new Predefiniti(proprieta.capitale(), proprieta.rischioPerOperazione(), proprieta.tipoOrdine(),
                tariffe.attuali());
    }

    @PostMapping
    public EsitoValutazione valuta(@Valid @RequestBody RichiestaValutazione richiesta) {
        return servizio.valuta(richiesta);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> incoerente(IllegalArgumentException e) {
        return Map.of("errore", e.getMessage());
    }
}
