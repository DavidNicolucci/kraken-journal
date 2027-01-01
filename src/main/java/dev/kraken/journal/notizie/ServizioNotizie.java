package dev.kraken.journal.notizie;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import dev.kraken.journal.notizie.ProprietaNotizie.Sito;
import dev.kraken.journal.notizie.dto.Notizia;
import dev.kraken.journal.notizie.dto.NotizieMoneta;
import dev.kraken.journal.notizie.dto.RispostaNotizie;
import dev.kraken.journal.scansione.ProprietaScansione;

/**
 * Le notizie recenti che nominano le monete della watchlist.
 *
 * Servono a capire perche' una moneta si muove, non a decidere se comprarla:
 * la scansione, il registro e la verifica storica non chiamano questa classe.
 */
@Service
public class ServizioNotizie {

    private static final Logger log = LoggerFactory.getLogger(ServizioNotizie.class);

    private final LettoreRss lettore;
    private final ProprietaNotizie proprieta;
    private final List<String> watchlist;
    private final Map<Sito, Scaricate> inMemoria = new ConcurrentHashMap<>();

    private record Scaricate(Instant istante, List<Notizia> notizie) {}

    public ServizioNotizie(LettoreRss lettore, ProprietaNotizie proprieta, ProprietaScansione scansione) {
        this.lettore = lettore;
        this.proprieta = proprieta;
        this.watchlist = scansione.watchlist();
        watchlist.stream().filter(coppia -> !proprieta.nomi().containsKey(coppia)).forEach(coppia ->
                log.warn("{} non ha parole in notizie.nomi: le sue notizie non si trovano", coppia));
    }

    public RispostaNotizie notizie() {
        Instant daQuando = Instant.now().minus(Duration.ofDays(proprieta.giorni()));
        List<Notizia> recenti = new ArrayList<>();
        List<String> nonRaggiunti = new ArrayList<>();
        for (Sito sito : proprieta.siti()) {
            try {
                recenti.addAll(scarica(sito));
            } catch (RuntimeException e) {
                log.warn("Notizie di {} non disponibili: {}", sito.nome(), e.getMessage());
                nonRaggiunti.add(sito.nome());
            }
        }
        recenti.removeIf(notizia -> notizia.pubblicata().isBefore(daQuando));
        recenti.sort(Comparator.comparing(Notizia::pubblicata).reversed());
        return new RispostaNotizie(proprieta.giorni(), proprieta.siti().stream().map(Sito::nome).toList(), nonRaggiunti,
                watchlist.stream().map(coppia -> perMoneta(coppia, recenti)).toList());
    }

    /** Un sito che non risponde non resta in memoria: si riprova alla prossima apertura. */
    private List<Notizia> scarica(Sito sito) {
        Scaricate precedenti = inMemoria.get(sito);
        Instant scadenza = Instant.now().minus(Duration.ofMinutes(proprieta.minutiInMemoria()));
        if (precedenti != null && precedenti.istante().isAfter(scadenza)) {
            return precedenti.notizie();
        }
        List<Notizia> notizie = lettore.leggi(sito);
        inMemoria.put(sito, new Scaricate(Instant.now(), notizie));
        return notizie;
    }

    private NotizieMoneta perMoneta(String coppia, List<Notizia> recenti) {
        List<String> nomi = proprieta.nomi().getOrDefault(coppia, List.of());
        if (nomi.isEmpty()) {
            return new NotizieMoneta(coppia, 0, List.of());
        }
        Pattern parole = parole(nomi);
        List<Notizia> trovate = recenti.stream().filter(n -> parole.matcher(n.titolo()).find()).toList();
        return new NotizieMoneta(coppia, trovate.size(), trovate.stream().limit(proprieta.perMoneta()).toList());
    }

    /**
     * Parole intere e con le maiuscole come sono scritte: "Zcash nears $1K" non
     * parla di NEAR, e "links" non parla di LINK.
     */
    private static Pattern parole(List<String> nomi) {
        String alternative = nomi.stream().map(Pattern::quote).collect(Collectors.joining("|"));
        return Pattern.compile("(?<![\\p{L}\\p{N}])(" + alternative + ")(?![\\p{L}\\p{N}])");
    }
}
