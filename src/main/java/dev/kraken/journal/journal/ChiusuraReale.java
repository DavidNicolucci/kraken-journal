package dev.kraken.journal.journal;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import dev.kraken.journal.journal.dto.JournalStats;
import dev.kraken.journal.journal.dto.OperazioneChiusa;
import dev.kraken.journal.journal.dto.Ordine;
import dev.kraken.journal.kraken.PairResolver;
import dev.kraken.journal.registro.OperazioneRegistrata;
import dev.kraken.journal.registro.RisolutoreOperazione;
import dev.kraken.journal.registro.StatoOperazione;
import dev.kraken.journal.scansione.MatematicaOperazione;
import dev.kraken.journal.scansione.TipoOrdine;

/**
 * Come e' finita un'operazione reale, letto dagli ordini su Kraken invece che
 * simulato sulle candele: il prezzo vero di uscita, lo slittamento allo stop,
 * un'uscita anticipata. Funzione pura, come {@link RisolutoreOperazione}.
 *
 * L'operazione e' il giro che contiene il primo acquisto sulla moneta nei
 * giorni dopo la registrazione (gli stessi di E8). Il risultato in R e' quello
 * del giro diviso il rischio pianificato: quantita' registrata per perdita per
 * unita'. Se si e' comprato il doppio, l'R lo dice.
 *
 * Se la moneta era gia' in carico prima della registrazione il giro comprende
 * anche gli acquisti vecchi: allora si misurano solo quelli dell'operazione.
 *
 * Resta aperta, e si chiude a mano, quando Kraken non basta: giro ancora in
 * corso, risultato non calcolabile, giro in una valuta diversa da quella
 * registrata, o moneta comprata poco prima della registrazione o appena dopo
 * la finestra. Un acquisto ancora piu' tardi trova l'operazione gia' "mai
 * eseguita": per questo l'ordine non riempito si annulla a fine finestra.
 */
final class ChiusuraReale {

    /** L'esito: una chiusura, oppure un'operazione mai aperta. */
    record Esito(RisolutoreOperazione.Chiusura chiusura, boolean nonEseguita) {
        static final Esito NON_ESEGUITA = new Esito(null, true);
    }

    private ChiusuraReale() {
    }

    /**
     * @param stats calcolate su tutto lo storico, con il ledger letto: senza,
     *        un acquisto dall'app non si vedrebbe e l'operazione risulterebbe
     *        mai eseguita.
     * @return vuoto se l'operazione e' ancora aperta o va chiusa a mano.
     */
    static Optional<Esito> di(OperazioneRegistrata operazione, TipoOrdine tipoOrdine, JournalStats stats,
                              Duration finestra, Instant adesso, PairResolver pairResolver) {
        PairResolver.Pair coppia = pairResolver.resolve(operazione.coppia());
        Instant registrazione = operazione.dataRegistrazione();
        Instant limite = registrazione.plus(finestra);

        Optional<Ordine> acquisto = stats.ordini().stream()
                .filter(o -> o.acquisto() && !o.conversione() && o.moneta().equals(coppia.base())
                        && !o.istante().isBefore(registrazione) && !o.istante().isAfter(limite))
                .min(Comparator.comparing(Ordine::istante));
        if (acquisto.isEmpty()) {
            return !adesso.isAfter(limite) || compratoFuoriFinestra(stats, coppia.base(), registrazione, finestra)
                    ? Optional.empty() : Optional.of(Esito.NON_ESEGUITA);
        }
        Instant comprato = acquisto.get().istante();
        Optional<OperazioneChiusa> giro = stats.operazioniChiuse().stream()
                .filter(g -> g.coppia().startsWith(coppia.base() + "/")
                        && !g.apertura().isAfter(comprato) && !g.chiusura().isBefore(comprato))
                .findFirst();
        double rischio = operazione.quantita()
                * MatematicaOperazione.rischioPerUnita(operazione.entrata(), operazione.stop(), tipoOrdine);
        boolean giaInCarico = giro.map(g -> g.apertura().isBefore(registrazione))
                .orElseGet(() -> stats.posizioniAperte().stream()
                        .anyMatch(p -> p.moneta().equals(coppia.base()) && p.apertaDal().isBefore(registrazione)));
        if (giaInCarico) {
            return rischio <= 0 ? Optional.empty() : soloLaParteNuova(operazione, rischio, stats, coppia, limite);
        }
        if (giro.isEmpty() || giro.get().risultato() == null || giro.get().prezzoMedioUscita() == null
                || !giro.get().valuta().equals(coppia.quote()) || rischio <= 0) {
            return Optional.empty();
        }

        double uscita = giro.get().prezzoMedioUscita().doubleValue();
        BigDecimal risultato = giro.get().risultato();
        return Optional.of(new Esito(new RisolutoreOperazione.Chiusura(
                StatoOperazione.dallUscita(uscita, operazione.stop(), operazione.obiettivo()),
                giro.get().chiusura(), uscita, risultato.doubleValue() / rischio), false));
    }

    /**
     * La moneta e' stata comprata, ma prima della registrazione o dopo la
     * finestra, ed era ancora in carico dopo la registrazione. Non si sa se e'
     * questa operazione: resta aperta e si chiude a mano, invece di liberare il
     * posto di una posizione che c'e' davvero.
     */
    private static boolean compratoFuoriFinestra(JournalStats stats, String moneta, Instant registrazione, Duration finestra) {
        return stats.ordini().stream()
                .filter(o -> o.acquisto() && !o.conversione() && o.moneta().equals(moneta)
                        && !o.istante().isBefore(registrazione.minus(finestra)))
                .anyMatch(o -> stats.operazioniChiuse().stream().noneMatch(g -> g.coppia().startsWith(moneta + "/")
                        && !g.apertura().isAfter(o.istante()) && !g.chiusura().isBefore(o.istante())
                        && g.chiusura().isBefore(registrazione)));
    }

    /**
     * La moneta era gia' in carico prima della registrazione: il giro intero
     * porterebbe nell'R anche il risultato degli acquisti vecchi. Si misurano
     * solo gli acquisti dell'operazione, contro le prime vendite che arrivano
     * dopo, fino a coprirne la quantita'.
     */
    private static Optional<Esito> soloLaParteNuova(OperazioneRegistrata operazione, double rischio, JournalStats stats,
                                                    PairResolver.Pair coppia, Instant limite) {
        List<Ordine> ordini = stats.ordini().stream()
                .filter(o -> !o.conversione() && o.moneta().equals(coppia.base())
                        && !o.istante().isBefore(operazione.dataRegistrazione()))
                .sorted(Comparator.comparing(Ordine::istante)).toList();
        double comprata = 0;
        double costo = 0;
        double venduta = 0;
        double incassato = 0;
        double commissioni = 0;
        for (Ordine o : ordini) {
            double quantita = o.quantita().doubleValue();
            if (o.acquisto() && o.istante().isAfter(limite) || !o.acquisto() && comprata == 0 || quantita <= 0) {
                continue;
            }
            if (!o.valuta().equals(coppia.quote())) {
                return Optional.empty();
            }
            if (o.acquisto()) {
                comprata += quantita;
                costo += o.controvalore().add(o.commissione()).doubleValue();
                continue;
            }
            // Di una vendita piu' grande conta solo la parte che copre l'operazione.
            double quota = Math.min(quantita, comprata - venduta) / quantita;
            venduta += quantita * quota;
            incassato += o.controvalore().doubleValue() * quota;
            commissioni += o.commissione().doubleValue() * quota;
            if (comprata - venduta <= comprata * GeneratoreCommento.QUOTA_ESAURITA) {
                double uscita = incassato / venduta;
                double risultato = incassato - commissioni - costo * venduta / comprata;
                return Optional.of(new Esito(new RisolutoreOperazione.Chiusura(
                        StatoOperazione.dallUscita(uscita, operazione.stop(), operazione.obiettivo()),
                        o.istante(), uscita, risultato / rischio), false));
            }
        }
        return Optional.empty();
    }
}
