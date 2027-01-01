package dev.kraken.journal.notizie.dto;

import java.util.List;

/**
 * @param trovate quante notizie parlano della coppia: possono essere piu' di
 *        quelle mostrate, e la pagina lo dice.
 * @param notizie le piu' recenti, dalla piu' nuova.
 */
public record NotizieMoneta(String coppia, int trovate, List<Notizia> notizie) {}
