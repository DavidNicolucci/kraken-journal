package dev.kraken.journal.notizie;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import dev.kraken.journal.notizie.dto.Riassunto;
import dev.kraken.journal.notizie.dto.Riassunto.Fonte;
import dev.kraken.journal.notizie.dto.Riassunto.Voce;

/**
 * Legge il file che un'attivita' programmata di Claude scrive ogni mattina.
 * Si rilegge a ogni richiesta: il file cambia mentre l'app e' accesa.
 */
@Component
public class LettoreRiassunto {

    private final ObjectMapper mapper;
    private final Path file;

    public LettoreRiassunto(ObjectMapper mapper, ProprietaNotizie proprieta) {
        this.mapper = mapper;
        this.file = Path.of(proprieta.riassunto());
    }

    public Riassunto leggi() {
        if (!Files.exists(file)) {
            return new Riassunto(null, List.of());
        }
        try {
            Riassunto riassunto = mapper.readValue(file.toFile(), Riassunto.class);
            return new Riassunto(riassunto.scritto(), riassunto.monete().stream().map(LettoreRiassunto::soloLinkWeb).toList());
        } catch (JacksonException e) {
            throw new UncheckedIOException("Il file " + file + " non si legge", new IOException(e));
        }
    }

    /** I link finiscono in un href della pagina: solo indirizzi web. */
    private static Voce soloLinkWeb(Voce voce) {
        List<Fonte> fonti = voce.fonti().stream().filter(fonte -> fonte.link().startsWith("https://")).toList();
        return new Voce(voce.coppia(), voce.tono(), voce.testo(), fonti);
    }
}
