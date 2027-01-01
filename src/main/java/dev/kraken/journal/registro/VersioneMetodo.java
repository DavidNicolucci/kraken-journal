package dev.kraken.journal.registro;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Con quali regole e' nata un'operazione del registro.
 *
 * Il trigger resta BREAKOUT_20_GIORNI anche quando le regole cambiano: senza
 * questa distinzione le operazioni nate con regole diverse finivano nella
 * stessa media. La versione si ricava dalla data di registrazione, quindi non
 * serve una colonna nel database.
 *
 * Quando si cambia una regola o una soglia in application.yml si aggiunge qui
 * una riga, in fondo, con il giorno del cambio (e il suo nome in scansione.html).
 */
public enum VersioneMetodo {

    /** Tutto quello che c'era prima del 28/11/2026. */
    PRECEDENTE(LocalDate.MIN),
    /** Decidono solo LIQUIDITA, TREND e BREAKOUT. */
    TRE_CONTROLLI(LocalDate.of(2026, 11, 28));

    private final LocalDate dal;

    VersioneMetodo(LocalDate dal) {
        this.dal = dal;
    }

    /** L'ultima versione gia' iniziata quel giorno. */
    public static VersioneMetodo del(Instant dataRegistrazione) {
        LocalDate giorno = LocalDate.ofInstant(dataRegistrazione, ZoneOffset.UTC);
        VersioneMetodo trovata = PRECEDENTE;
        for (VersioneMetodo versione : values()) {
            if (!giorno.isBefore(versione.dal)) {
                trovata = versione;
            }
        }
        return trovata;
    }
}
