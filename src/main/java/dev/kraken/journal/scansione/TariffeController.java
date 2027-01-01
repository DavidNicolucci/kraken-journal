package dev.kraken.journal.scansione;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Le tariffe di Kraken per le pagine.
 *
 * Lo 0,40 e lo 0,80 erano scritti anche nelle tacche del journal: adesso la
 * fonte e' una, {@link TipoOrdine}. Il calcolatore invece le chiede a Kraken.
 */
@RestController
@RequestMapping("/api/tariffe")
public class TariffeController {

    /** In percentuale, come le mostra Kraken: 0.40 e non 0.004. */
    @GetMapping
    public Map<TipoOrdine, BigDecimal> tariffe() {
        Map<TipoOrdine, BigDecimal> tariffe = new EnumMap<>(TipoOrdine.class);
        for (TipoOrdine tipo : TipoOrdine.values()) {
            tariffe.put(tipo, BigDecimal.valueOf(tipo.commissione()).movePointRight(2).stripTrailingZeros());
        }
        return tariffe;
    }
}
