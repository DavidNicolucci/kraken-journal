package dev.kraken.journal.notizie.dto;

import java.time.Instant;
import java.util.List;

import dev.kraken.journal.notizie.Tono;

/**
 * Il riassunto del mattino. Lo scrive Claude, non l'app: qui si legge soltanto.
 *
 * @param scritto quando e' stato scritto; null se non c'e' ancora nessun riassunto.
 * @param monete solo le monete con una notizia che vale la pena di leggere.
 */
public record Riassunto(Instant scritto, List<Voce> monete) {

    public record Voce(String coppia, Tono tono, String testo, List<Fonte> fonti) {}

    public record Fonte(String nome, String link) {}
}
