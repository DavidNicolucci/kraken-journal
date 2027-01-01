package dev.kraken.journal.verifica;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import dev.kraken.journal.mercato.dto.Candela;
import dev.kraken.journal.registro.OperazioneRegistrata;
import dev.kraken.journal.registro.RisolutoreOperazione;
import dev.kraken.journal.registro.RisolutoreOperazione.Chiusura;
import dev.kraken.journal.registro.Statistica;
import dev.kraken.journal.registro.StatoOperazione;
import dev.kraken.journal.registro.Trigger;
import dev.kraken.journal.scansione.CalcolatoreIndicatori;
import dev.kraken.journal.scansione.Checklist;
import dev.kraken.journal.scansione.Controllo;
import dev.kraken.journal.scansione.Esito;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.ValutatoreSetup;
import dev.kraken.journal.scansione.dto.EsitoControllo;
import dev.kraken.journal.scansione.dto.Indicatori;
import dev.kraken.journal.scansione.dto.Piano;
import dev.kraken.journal.verifica.dto.OperazioneStorica;
import dev.kraken.journal.verifica.dto.Riepilogo;

/**
 * Il metodo di oggi fatto girare sul passato, un giorno alla volta.
 *
 * Niente qui e' una regola nuova: gli indicatori sono quelli della scansione,
 * i controlli sono la stessa Checklist, il piano lo fa lo stesso
 * ValutatoreSetup e l'esito lo decide lo stesso RisolutoreOperazione del
 * registro. Se la verifica avesse le sue copie, misurerebbe un altro metodo.
 *
 * Per ogni candela chiusa si guardano solo le candele fino a quella, come la
 * mattina dopo la vedeva il lavoro giornaliero. Le differenze dal vivo, tutte
 * dichiarate:
 * - il controvalore delle 24 ore e' quello della candela, non del ticker;
 * - il giorno di entrata si legge sulla candela giornaliera, perche' le
 *   orarie di Kraken non arrivano cosi' indietro. Vale la regola pessimistica
 *   del risolutore: lo stop conta, anche se toccato prima dell'entrata, e
 *   l'obiettivo no;
 * - l'ordine limite si riempie sempre. E' la sola differenza ottimistica: dal
 *   vivo, se il prezzo scappa subito, non si entra proprio nei casi migliori.
 *
 * L'entrata e' il prezzo vero dell'ora del lavoro giornaliero. Va chiesto a
 * Kraken un giorno per volta, quindi si chiede solo quando i controlli che non
 * dipendono da quel prezzo sono superati. Negli altri giorni PREZZO_ATTUALE e
 * AMPIEZZA_STOP, se attivi, si contano sull'apertura della candela.
 *
 * Come nel registro, una coppia con un'operazione aperta non ne apre un'altra.
 * Le coppie invece non si limitano fra loro: le analisi su carta non hanno tetto.
 */
final class VerificaStorica {

    /** I controlli che cambiano col prezzo del mattino; gli altri guardano solo le candele chiuse. */
    private static final Set<Controllo> COL_PREZZO_DEL_MATTINO = EnumSet.of(Controllo.PREZZO_ATTUALE, Controllo.AMPIEZZA_STOP);

    private VerificaStorica() {
    }

    /**
     * Quello che e' successo su una coppia.
     *
     * @param senzaPrezzo le mattine con una rottura ma senza il prezzo di quell'ora: non simulate
     */
    record EsitoCoppia(List<OperazioneStorica> operazioni, int giorni, Map<Controllo, Integer> bocciature, Instant dal,
                       List<Instant> senzaPrezzo) {
    }

    /**
     * @param oraDelLavoro dall'inizio di un giorno all'istante in cui gira il lavoro giornaliero
     * @param prezzoAlle il prezzo della coppia a un istante, null se non disponibile
     */
    static EsitoCoppia simula(String coppia, List<Candela> candele, ProprietaScansione proprieta, ValutatoreSetup valutatore,
                              UnaryOperator<Instant> oraDelLavoro, Function<Instant, Double> prezzoAlle) {
        List<OperazioneStorica> operazioni = new ArrayList<>();
        Map<Controllo, Integer> bocciature = new EnumMap<>(Controllo.class);
        List<Instant> senzaPrezzo = new ArrayList<>();
        Instant occupataFino = Instant.MIN;
        int giorni = 0;

        for (int t = CalcolatoreIndicatori.CANDELE_MINIME - 1; t + 1 < candele.size(); t++) {
            Candela mattino = candele.get(t + 1);
            Indicatori indicatori = CalcolatoreIndicatori.calcola(candele.subList(0, t + 1),
                    proprieta.giorniMinimoStop(), proprieta.giorniBreakout());
            double controvalore = candele.get(t).controvalore();
            Instant registrazione = oraDelLavoro.apply(mattino.istante());
            Double prezzo = null;
            Piano piano = valutatore.valuta(mattino.apertura(), indicatori);
            List<EsitoControllo> controlli = Checklist.controlla(controvalore, mattino.apertura(), indicatori, piano, proprieta);

            if (mattino.istante().isAfter(occupataFino) && controlli.stream()
                    .allMatch(c -> c.esito() == Esito.SUPERATO || COL_PREZZO_DEL_MATTINO.contains(c.controllo()))) {
                prezzo = prezzoAlle.apply(registrazione);
                if (prezzo == null) {
                    senzaPrezzo.add(registrazione);
                } else {
                    piano = valutatore.valuta(prezzo, indicatori);
                    controlli = Checklist.controlla(controvalore, prezzo, indicatori, piano, proprieta);
                }
            }
            giorni++;
            controlli.stream().filter(c -> c.esito() != Esito.SUPERATO)
                    .forEach(c -> bocciature.merge(c.controllo(), 1, Integer::sum));

            // Un prezzo gia' sotto lo stop non si registra: lo rifiuta anche il registro.
            if (prezzo != null && prezzo > piano.stop() && controlli.stream().allMatch(c -> c.esito() == Esito.SUPERATO)) {
                OperazioneStorica operazione = apri(coppia, indicatori, piano, registrazione, candele.subList(t + 1, candele.size()), proprieta);
                operazioni.add(operazione);
                // Il time stop scade a mezzanotte, l'inizio di una mattina: alle nove il lavoro
                // chiude l'operazione e ne puo' gia' registrare un'altra, quindi quella mattina e' libera.
                occupataFino = operazione.chiusura() == null ? Instant.MAX
                        : operazione.stato() == StatoOperazione.CHIUSA_PER_TEMPO ? operazione.chiusura().minusMillis(1)
                        : operazione.chiusura();
            }
        }
        Instant dal = candele.size() > CalcolatoreIndicatori.CANDELE_MINIME
                ? candele.get(CalcolatoreIndicatori.CANDELE_MINIME - 1).istante() : null;
        return new EsitoCoppia(operazioni, giorni, bocciature, dal, senzaPrezzo);
    }

    private static OperazioneStorica apri(String coppia, Indicatori indicatori, Piano piano, Instant registrazione,
                                          List<Candela> dopo, ProprietaScansione proprieta) {
        OperazioneRegistrata operazione = new OperazioneRegistrata(coppia, Trigger.BREAKOUT_20_GIORNI,
                piano.entrata(), piano.stop(), piano.obiettivo(), piano.quantita(), piano.rapporto(),
                "verifica storica", false, registrazione, proprieta.tipoOrdine(), proprieta.giorniTimeStop());
        Chiusura chiusura = RisolutoreOperazione.risolvi(operazione, dopo, List.of(), proprieta.tipoOrdine());
        return new OperazioneStorica(coppia, indicatori.istanteUltimaCandela(), piano.entrata(), piano.stop(),
                piano.obiettivo(), piano.rapporto(),
                chiusura == null ? StatoOperazione.APERTA : chiusura.stato(),
                chiusura == null ? null : chiusura.quando(),
                chiusura == null ? null : chiusura.prezzoUscita(),
                chiusura == null ? null : chiusura.risultatoInR());
    }

    /** Il criterio del registro: la media conta solo tolto il margine, e sotto la soglia di casi non conta. */
    static Riepilogo riepilogo(String coppia, List<OperazioneStorica> operazioni, int casiPerGiudizio) {
        double[] risultati = operazioni.stream().filter(o -> o.risultatoInR() != null)
                .mapToDouble(OperazioneStorica::risultatoInR).toArray();
        Double media = risultati.length == 0 ? null : Statistica.media(risultati);
        Double margine = Statistica.margine95(risultati);
        return new Riepilogo(coppia, operazioni.size(), risultati.length,
                conta(operazioni, StatoOperazione.CHIUSA_ALL_OBIETTIVO),
                conta(operazioni, StatoOperazione.CHIUSA_ALLO_STOP),
                conta(operazioni, StatoOperazione.CHIUSA_PER_TEMPO),
                media, margine,
                Arrays.stream(risultati).sum(),
                risultati.length == 0 ? 0 : (double) Arrays.stream(risultati).filter(r -> r > 0).count() / risultati.length,
                giudizio(risultati.length, media, margine, casiPerGiudizio));
    }

    private static int conta(List<OperazioneStorica> operazioni, StatoOperazione stato) {
        return (int) operazioni.stream().filter(o -> o.stato() == stato).count();
    }

    private static Giudizio giudizio(int chiuse, Double media, Double margine, int casiPerGiudizio) {
        if (chiuse < casiPerGiudizio || margine == null) {
            return Giudizio.POCHI_CASI;
        }
        return media - margine > 0 ? Giudizio.POSITIVO : media + margine < 0 ? Giudizio.NEGATIVO : Giudizio.INCERTO;
    }
}
