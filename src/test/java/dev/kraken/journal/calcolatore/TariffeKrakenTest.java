package dev.kraken.journal.calcolatore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.kraken.journal.kraken.KrakenApiException;
import dev.kraken.journal.kraken.KrakenClient;
import dev.kraken.journal.kraken.dto.TradeVolumeResult;
import dev.kraken.journal.kraken.dto.TradeVolumeResult.Tariffa;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.TipoOrdine;

class TariffeKrakenTest {

    private final KrakenClient kraken = mock(KrakenClient.class);
    private final TariffeKraken tariffe = new TariffeKraken(kraken, new ProprietaScansione(List.of("XBTEUR"), 1_000_000,
            12, 5, 10, 2.0, 203, 1, 5, 0.5, 15, 15, 2, TipoOrdine.LIMITE, 20, 1.5, null));

    @Test
    void leggeLeTariffeDelContoUnaVoltaSola() {
        when(kraken.fetchTariffe("XBTEUR")).thenReturn(new TradeVolumeResult(
                Map.of("XXBTZEUR", new Tariffa(0.60)), Map.of("XXBTZEUR", new Tariffa(0.30))));

        tariffe.attuali();

        assertEquals(new TariffeKraken.Tariffe(0.30, 0.60, null), tariffe.attuali());
        verify(kraken, times(1)).fetchTariffe("XBTEUR");
    }

    /** Senza il permesso il calcolatore funziona lo stesso, ma dice da dove vengono i numeri. */
    @Test
    void senzaPermessoUsaLeTariffeScritteELoDice() {
        when(kraken.fetchTariffe("XBTEUR"))
                .thenThrow(new KrakenApiException("/0/private/TradeVolume", List.of("EGeneral:Permission denied")));

        var lette = tariffe.attuali();

        assertEquals(0.40, lette.limite(), 0.000001);
        assertEquals(0.80, lette.mercato(), 0.000001);
        assertEquals("alla chiave manca il permesso Query Funds", lette.problema());
    }

    @Test
    void unaRispostaSenzaTariffeNonFermaIlCalcolatore() {
        when(kraken.fetchTariffe("XBTEUR")).thenReturn(new TradeVolumeResult(null, null));

        assertEquals("Kraken non le ha date", tariffe.attuali().problema());
    }
}
