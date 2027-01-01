package dev.kraken.journal.notizie;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Le notizie mostrate sotto la scansione. Si leggono e basta: nessun controllo
 * della checklist le usa.
 *
 * @param giorni quanto indietro si guarda.
 * @param perMoneta quante notizie si mostrano al massimo per ogni coppia.
 * @param minutiInMemoria per quanto si riusano i titoli gia' scaricati, invece
 *        di richiederli al sito a ogni apertura della pagina.
 * @param riassunto il file con il riassunto del mattino, scritto da Claude.
 * @param siti i siti da leggere, con l'indirizzo del loro feed RSS.
 * @param nomi per ogni coppia, le parole che la indicano in un titolo.
 */
@ConfigurationProperties(prefix = "notizie")
public record ProprietaNotizie(
        int giorni,
        int perMoneta,
        int minutiInMemoria,
        String riassunto,
        List<Sito> siti,
        Map<String, List<String>> nomi) {

    public record Sito(String nome, String indirizzo) {}
}
