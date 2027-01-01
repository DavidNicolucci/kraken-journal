package dev.kraken.journal.giornaliero;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalInt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import dev.kraken.journal.journal.TradingJournalService;
import dev.kraken.journal.registro.ServizioRegistro;
import dev.kraken.journal.registro.Trigger;
import dev.kraken.journal.registro.dto.NuovaOperazione;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.ServizioScansione;
import dev.kraken.journal.scansione.dto.Candidato;
import dev.kraken.journal.scansione.dto.RispostaScansione;

/**
 * Il lavoro del mattino, alle 9 (giornaliero.cron): prima chiude quello che e' successo
 * stanotte, poi guarda cosa c'e' oggi e lo registra su carta.
 *
 * L'ordine non e' casuale. Risolvere prima significa che la scansione trova un
 * registro gia' aggiornato e che il conteggio delle posizioni aperte e' vero.
 *
 * Perche' il mattino e perche' con la zona oraria dichiarata: le candele
 * giornaliere di Kraken chiudono a mezzanotte UTC, cioe' all'una o alle due qui
 * a seconda della stagione. Alle 9 la candela di ieri e' chiusa da un
 * pezzo, sempre. La zona oraria va indicata esplicitamente nel cron: senza,
 * Spring userebbe il fuso di sistema e con l'ora legale il lavoro si
 * sposterebbe di un'ora due volte l'anno.
 *
 * REGISTRA TUTTE LE IDONEE SU CARTA, non solo quelle che si potrebbero
 * davvero aprire. E' la regola 2.3: il rischio si limita a due posizioni, la
 * misura no. La carta non costa commissioni, quindi non c'e' ragione di
 * buttare via un'osservazione solo perche' il capitale e' gia' impegnato.
 *
 * Se il computer e' spento a quell'ora il lavoro salta. Il risolutore recupera
 * da solo, perche' riparte sempre dalla data di registrazione; le idonee di
 * quel giorno invece si perdono, ed e' il motivo per cui esiste l'avvio a mano.
 */
@Component
public class LavoroGiornaliero {

    private static final Logger log = LoggerFactory.getLogger(LavoroGiornaliero.class);

    /** Alle 9 il computer si e' appena acceso e la rete puo' non esserci: si riprova per dieci minuti. */
    private static final int TENTATIVI = 6;
    private static final Duration ATTESA_FRA_TENTATIVI = Duration.ofMinutes(2);

    private final ServizioScansione servizioScansione;
    private final ServizioRegistro servizioRegistro;
    private final TradingJournalService journal;
    private final ProprietaScansione proprieta;
    private final BackupRegistro backup;
    private final Duration attesaFraTentativi;

    @Autowired
    public LavoroGiornaliero(ServizioScansione servizioScansione, ServizioRegistro servizioRegistro,
                             TradingJournalService journal, ProprietaScansione proprieta,
                             BackupRegistro backup) {
        this(servizioScansione, servizioRegistro, journal, proprieta, backup, ATTESA_FRA_TENTATIVI);
    }

    /** Per i test: un'attesa vera fra i tentativi li renderebbe lenti. */
    LavoroGiornaliero(ServizioScansione servizioScansione, ServizioRegistro servizioRegistro,
                      TradingJournalService journal, ProprietaScansione proprieta,
                      BackupRegistro backup, Duration attesaFraTentativi) {
        this.servizioScansione = servizioScansione;
        this.servizioRegistro = servizioRegistro;
        this.journal = journal;
        this.proprieta = proprieta;
        this.backup = backup;
        this.attesaFraTentativi = attesaFraTentativi;
    }

    /**
     * Il metodo pianificato non restituisce niente ed e' separato da quello che
     * fa il lavoro: Spring tratta in modo speciale i valori di ritorno dei
     * metodi annotati, e un metodo void toglie ogni ambiguita'.
     *
     * Riprova se Kraken non risponde, anche solo sui dati del conto, o se manca
     * qualche coppia. Rifarlo non
     * raddoppia niente: una coppia gia' aperta non si registra due volte.
     */
    @Scheduled(cron = "${giornaliero.cron}", zone = "${giornaliero.fuso}")
    void eseguiPianificato() {
        for (int tentativo = 1; !completo(tentativo) && tentativo < TENTATIVI; tentativo++) {
            try {
                Thread.sleep(attesaFraTentativi);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private boolean completo(int tentativo) {
        try {
            EsitoLavoro esito = esegui();
            if (esito.realiLette() && esito.coppieEsaminate() == esito.coppieInWatchlist()) {
                return true;
            }
            log.warn("Lavoro giornaliero, tentativo {} di {}: esaminate {} coppie su {}, operazioni reali {}", tentativo, TENTATIVI,
                    esito.coppieEsaminate(), esito.coppieInWatchlist(), esito.realiLette() ? "lette" : "non lette");
        } catch (RuntimeException e) {
            log.warn("Lavoro giornaliero non riuscito, tentativo {} di {}", tentativo, TENTATIVI, e);
        }
        return false;
    }

    /**
     * Chiude quello che si e' risolto: la carta sulle candele, le operazioni
     * reali dagli ordini letti da Kraken.
     */
    public int risolvi() {
        return servizioRegistro.risolviAperte() + journal.chiudiOperazioniReali().orElse(0);
    }

    /**
     * Il backup viene per ultimo, cosi' contiene le registrazioni di oggi, e si
     * fa anche se il lavoro fallisce (Kraken che non risponde, per esempio).
     * Uno alla volta: avviato a mano mentre gira quello delle 9, aspetta.
     */
    public synchronized EsitoLavoro esegui() {
        try {
            return lavora();
        } finally {
            backup.esegui();
        }
    }

    private EsitoLavoro lavora() {
        int chiuseSuCarta = servizioRegistro.risolviAperte();
        OptionalInt chiuseReali = journal.chiudiOperazioniReali();
        int chiuse = chiuseSuCarta + chiuseReali.orElse(0);

        RispostaScansione scansione = servizioScansione.scansiona();

        // Ordinate per rotazione: prima le coppie su cui si e' operato meno.
        // Chi esce per primo e' la candidata da prendere per davvero, se c'e'
        // spazio nelle due posizioni. Non e' una previsione, e' un criterio che
        // allarga il campione invece di concentrarlo (regola 2.3).
        List<Candidato> idonee = scansione.candidati().stream()
                .filter(Candidato::tuttiSuperati)
                .sorted(Comparator.comparingLong(c -> servizioRegistro.quanteVolteRegistrata(c.coppia())))
                .toList();

        long registrate = idonee.stream().filter(c -> !servizioRegistro.giaApertaSu(c.coppia()))
                .filter(c -> servizioRegistro.registraSuCarta(daCandidato(c)) != null)
                .count();

        long aperteReali = servizioRegistro.posizioniRealiAperte();
        if (aperteReali >= proprieta.posizioniMassime() && !idonee.isEmpty()) {
            log.info("Posizioni reali gia' al massimo ({}): le idonee di oggi restano solo su carta",
                    proprieta.posizioniMassime());
        }
        log.info("Lavoro giornaliero: {} operazioni chiuse, {} coppie esaminate su {}, {} idonee, {} registrate su carta",
                chiuse, scansione.esaminate(), scansione.inWatchlist(), idonee.size(), registrate);

        String scelta = aperteReali >= proprieta.posizioniMassime() ? null
                : idonee.stream().map(Candidato::coppia).filter(c -> !servizioRegistro.realeApertaSu(c)).findFirst().orElse(null);
        return new EsitoLavoro(chiuse, scansione.esaminate(), scansione.inWatchlist(), idonee.size(), registrate, aperteReali,
                scelta, chiuseReali.isPresent());
    }

    private static NuovaOperazione daCandidato(Candidato c) {
        return new NuovaOperazione(c.coppia(), Trigger.BREAKOUT_20_GIORNI,
                c.piano().entrata(), c.piano().stop(), c.piano().obiettivo(), c.piano().quantita(),
                "Scansione automatica: tutti i controlli superati. RSI "
                        + String.format(java.util.Locale.ITALY, "%.1f", c.indicatori().rsi14())
                        + ", distanza dalla media "
                        + String.format(java.util.Locale.ITALY, "%.1f", c.indicatori().distanzaDallaMedia())
                        + "%, controvalore 24h "
                        + String.format(java.util.Locale.ITALY, "%.0f", c.quotazione().controvalore24h()),
                false);
    }

    /**
     * @param sceltaPerRotazione la coppia che la rotazione indica per prima, se
     *        c'e' spazio fra le posizioni reali. Null se oggi non c'e' niente, se
     *        le posizioni reali sono al massimo o se quella coppia e' gia' aperta davvero.
     * @param realiLette false se Kraken non ha risposto sui dati del conto: le operazioni reali vanno riprovate.
     */
    public record EsitoLavoro(int operazioniChiuse, int coppieEsaminate, int coppieInWatchlist, int coppieIdonee, long registrateSuCarta,
                              long posizioniRealiAperte, String sceltaPerRotazione, boolean realiLette) {
    }
}
