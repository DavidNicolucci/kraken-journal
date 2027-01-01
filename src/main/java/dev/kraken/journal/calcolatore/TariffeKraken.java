package dev.kraken.journal.calcolatore;

import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.kraken.journal.kraken.KrakenApiException;
import dev.kraken.journal.kraken.KrakenClient;
import dev.kraken.journal.kraken.dto.TradeVolumeResult;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.TipoOrdine;

/**
 * Le commissioni del calcolatore, chieste a Kraken: cambiano con il livello del
 * conto. Scansione, registro e verifica storica restano su {@link TipoOrdine}:
 * li' la tariffa fa parte del metodo.
 *
 * Se Kraken non le da' valgono quelle di TipoOrdine, e la pagina lo dice.
 */
@Component
public class TariffeKraken {

    private static final Logger log = LoggerFactory.getLogger(TariffeKraken.class);
    /** La pagina ricalcola a ogni tasto: senza memoria sarebbe una chiamata a Kraken ogni volta. */
    private static final Duration DURATA = Duration.ofMinutes(10);

    private final KrakenClient krakenClient;
    private final ProprietaScansione proprieta;
    private Tariffe ultime;
    private Instant scadenza = Instant.MIN;

    /**
     * @param limite   in percentuale: 0.40 e non 0.004
     * @param mercato  in percentuale
     * @param problema perche' non vengono da Kraken. Null se vengono da li'.
     */
    public record Tariffe(double limite, double mercato, String problema) {
    }

    public TariffeKraken(KrakenClient krakenClient, ProprietaScansione proprieta) {
        this.krakenClient = krakenClient;
        this.proprieta = proprieta;
    }

    public synchronized Tariffe attuali() {
        if (Instant.now().isAfter(scadenza)) {
            ultime = leggi();
            scadenza = Instant.now().plus(DURATA);
        }
        return ultime;
    }

    /** Il livello e' del conto, non della moneta: basta chiederlo per la prima coppia della watchlist. */
    private Tariffe leggi() {
        try {
            TradeVolumeResult risultato = krakenClient.fetchTariffe(proprieta.watchlist().get(0));
            return new Tariffe(risultato.feesMaker().values().iterator().next().fee(),
                    risultato.fees().values().iterator().next().fee(), null);
        } catch (RuntimeException e) {
            log.warn("Commissioni non lette da Kraken, uso quelle di TipoOrdine: {}", e.getMessage());
            return new Tariffe(TipoOrdine.LIMITE.commissione() * 100, TipoOrdine.MERCATO.commissione() * 100,
                    e instanceof KrakenApiException errore && errore.permessoNegato()
                            ? "alla chiave manca il permesso Query Funds" : "Kraken non le ha date");
        }
    }
}
