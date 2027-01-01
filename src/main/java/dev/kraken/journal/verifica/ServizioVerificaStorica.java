package dev.kraken.journal.verifica;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import dev.kraken.journal.mercato.Intervallo;
import dev.kraken.journal.mercato.MercatoClient;
import dev.kraken.journal.scansione.CalcolatoreIndicatori;
import dev.kraken.journal.scansione.Controllo;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.ValutatoreSetup;
import dev.kraken.journal.verifica.VerificaStorica.EsitoCoppia;
import dev.kraken.journal.verifica.dto.OperazioneStorica;
import dev.kraken.journal.verifica.dto.Riepilogo;
import dev.kraken.journal.verifica.dto.RispostaVerificaStorica;

/**
 * Fa girare il metodo di oggi sulle candele giornaliere della watchlist: le
 * stesse della scansione, dalla stessa cache. Kraken ne da' circa due anni,
 * quindi il passato contiene fasi di salita anche quando oggi il mercato
 * scende e la scansione non trova niente.
 */
@Service
public class ServizioVerificaStorica {

    private static final Logger log = LoggerFactory.getLogger(ServizioVerificaStorica.class);

    private final MercatoClient mercatoClient;
    private final ProprietaScansione proprieta;
    private final ValutatoreSetup valutatore;
    private final CronExpression cron;
    private final ZoneId fuso;

    /** @param cron lo stesso orario del lavoro giornaliero: la verifica entra al prezzo di quell'ora. */
    public ServizioVerificaStorica(MercatoClient mercatoClient, ProprietaScansione proprieta, ValutatoreSetup valutatore,
                                   @Value("${giornaliero.cron}") String cron, @Value("${giornaliero.fuso}") String fuso) {
        this.mercatoClient = mercatoClient;
        this.proprieta = proprieta;
        this.valutatore = valutatore;
        this.cron = CronExpression.parse(cron);
        this.fuso = ZoneId.of(fuso);
    }

    public RispostaVerificaStorica verifica() {
        int casiPerGiudizio = proprieta.registrazioniPerGiudizio();
        List<OperazioneStorica> operazioni = new ArrayList<>();
        List<Riepilogo> perCoppia = new ArrayList<>();
        Map<Controllo, Integer> bocciature = new EnumMap<>(Controllo.class);
        List<String> escluse = new ArrayList<>();
        List<Instant> inizi = new ArrayList<>();
        List<Instant> fini = new ArrayList<>();
        int giorni = 0;

        for (var voce : mercatoClient.candeleChiusePerCoppia(proprieta.watchlist(), Intervallo.GIORNALIERO).entrySet()) {
            String coppia = voce.getKey();
            var candele = voce.getValue();
            if (candele == null) {
                escluse.add(coppia + ": candele non disponibili");
                continue;
            }
            if (candele.size() <= CalcolatoreIndicatori.CANDELE_MINIME) {
                escluse.add(coppia + ": " + candele.size() + " candele, ne servono piu' di " + CalcolatoreIndicatori.CANDELE_MINIME);
                continue;
            }
            EsitoCoppia esito = VerificaStorica.simula(coppia, candele, proprieta, valutatore,
                    this::oraDelLavoro, istante -> prezzoAlle(coppia, istante));
            operazioni.addAll(esito.operazioni());
            perCoppia.add(VerificaStorica.riepilogo(coppia, esito.operazioni(), casiPerGiudizio));
            esito.bocciature().forEach((controllo, volte) -> bocciature.merge(controllo, volte, Integer::sum));
            giorni += esito.giorni();
            inizi.add(esito.dal());
            esito.senzaPrezzo().forEach(istante -> escluse.add(coppia + ", mattina del "
                    + istante.atZone(fuso).toLocalDate() + ": prezzo di entrata non disponibile"));
            fini.add(candele.get(candele.size() - 1).istante());
        }

        operazioni.sort(Comparator.comparing(OperazioneStorica::segnale).thenComparing(OperazioneStorica::coppia));
        return new RispostaVerificaStorica(Instant.now(),
                inizi.stream().filter(Objects::nonNull).min(Instant::compareTo).orElse(null),
                fini.stream().max(Instant::compareTo).orElse(null),
                giorni, bocciature, proprieta.rischioAmmesso(), casiPerGiudizio,
                VerificaStorica.riepilogo(null, operazioni, casiPerGiudizio),
                perCoppia, operazioni, List.copyOf(escluse));
    }

    /** La prima esecuzione del lavoro dopo la chiusura della candela: le 9:00 di quel giorno. */
    private Instant oraDelLavoro(Instant inizioGiorno) {
        return cron.next(inizioGiorno.atZone(fuso)).toInstant();
    }

    /** Null se Kraken non lo da': quella mattina finisce fra le escluse, non si inventa un prezzo. */
    private Double prezzoAlle(String coppia, Instant istante) {
        try {
            return mercatoClient.prezzoAlle(coppia, istante);
        } catch (RuntimeException e) {
            log.warn("Prezzo di {} alle {} non disponibile: {}", coppia, istante, e.getMessage());
            return null;
        }
    }
}
