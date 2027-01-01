package dev.kraken.journal.giornaliero;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import dev.kraken.journal.journal.TradingJournalService;
import dev.kraken.journal.mercato.dto.Quotazione;
import dev.kraken.journal.registro.OperazioneRegistrata;
import dev.kraken.journal.registro.ServizioRegistro;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.ServizioScansione;
import dev.kraken.journal.scansione.TipoOrdine;
import dev.kraken.journal.scansione.dto.Candidato;
import dev.kraken.journal.scansione.dto.Indicatori;
import dev.kraken.journal.scansione.dto.Piano;
import dev.kraken.journal.scansione.dto.RispostaScansione;

/** Il lavoro delle nove: riprova quando la rete non c'e', e propone solo una coppia che si puo' aprire. */
class LavoroGiornalieroTest {

    private final ServizioScansione scansione = mock(ServizioScansione.class);
    private final ServizioRegistro registro = mock(ServizioRegistro.class);
    private final TradingJournalService journal = mock(TradingJournalService.class);
    private final LavoroGiornaliero lavoro = new LavoroGiornaliero(scansione, registro, journal,
            new ProprietaScansione(List.of("XBTEUR", "ETHEUR"), 1_000_000, 12, 5, 10, 2.0, 203, 1, 5, 0.5, 15, 15, 2,
                    TipoOrdine.LIMITE, 20, 1.5, null), mock(BackupRegistro.class), Duration.ZERO);

    @BeforeEach
    void ogniRegistrazioneRiesce() {
        when(registro.registraSuCarta(any())).thenReturn(mock(OperazioneRegistrata.class));
        when(journal.chiudiOperazioniReali()).thenReturn(OptionalInt.of(0));
    }

    @Test
    void riprovaFinoAQuandoTutteLeCoppieSonoEsaminate() {
        when(scansione.scansiona()).thenThrow(new ResourceAccessException("rete assente"))
                .thenReturn(risposta("XBTEUR")).thenReturn(risposta("XBTEUR", "ETHEUR"));

        lavoro.eseguiPianificato();

        verify(scansione, times(3)).scansiona();
    }

    /** La scansione e' riuscita, ma Kraken non ha risposto sui dati del conto: le reali non aspettano domani. */
    @Test
    void riprovaAncheSeMancanoSoloLeOperazioniReali() {
        when(scansione.scansiona()).thenReturn(risposta("XBTEUR", "ETHEUR"));
        when(journal.chiudiOperazioniReali()).thenReturn(OptionalInt.empty(), OptionalInt.of(1));

        lavoro.eseguiPianificato();

        verify(journal, times(2)).chiudiOperazioniReali();
    }

    @Test
    void smetteDopoSeiTentativi() {
        when(scansione.scansiona()).thenThrow(new ResourceAccessException("rete assente"));

        lavoro.eseguiPianificato();

        verify(scansione, times(6)).scansiona();
    }

    @Test
    void laRotazioneSaltaLaCoppiaGiaApertaDavvero() {
        when(scansione.scansiona()).thenReturn(risposta("XBTEUR", "ETHEUR"));
        when(registro.realeApertaSu("XBTEUR")).thenReturn(true);

        var esito = lavoro.esegui();

        assertEquals("ETHEUR", esito.sceltaPerRotazione());
        assertEquals(2, esito.registrateSuCarta(), "su carta si registrano tutte");
    }

    @Test
    void conLePosizioniAlMassimoLaRotazioneNonPropone() {
        when(scansione.scansiona()).thenReturn(risposta("XBTEUR", "ETHEUR"));
        when(registro.posizioniRealiAperte()).thenReturn(2L);

        assertNull(lavoro.esegui().sceltaPerRotazione());
    }

    private static RispostaScansione risposta(String... coppie) {
        List<Candidato> candidati = List.of(coppie).stream().map(c -> Candidato.di(c,
                new Quotazione(c, 100, 1, 1, 1, 1, 1),
                new Indicatori(Instant.EPOCH, 100, 95, true, 60, 2, 1, 99, 95, 95, 99, 2, 1),
                new Piano(100, 95, 113, 5, 101, 0.3, 30, 2, 4, 2), List.of())).toList();
        return new RispostaScansione(Instant.EPOCH, candidati.size(), 2, candidati);
    }
}
