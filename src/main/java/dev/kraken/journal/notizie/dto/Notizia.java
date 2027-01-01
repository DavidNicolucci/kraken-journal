package dev.kraken.journal.notizie.dto;

import java.time.Instant;

/** Un titolo, con il sito che lo ha pubblicato e l'indirizzo dell'articolo. */
public record Notizia(String titolo, String link, String sito, Instant pubblicata) {}
