package dev.kraken.journal.notizie.dto;

import java.util.List;

/**
 * @param sitiNonRaggiunti i siti che non hanno risposto: senza dirlo, "nessuna
 *        notizia" e "non sono riuscito a leggere" sembrerebbero la stessa cosa.
 */
public record RispostaNotizie(int giorni, List<String> siti, List<String> sitiNonRaggiunti, List<NotizieMoneta> monete) {}
