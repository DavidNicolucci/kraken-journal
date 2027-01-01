package dev.kraken.journal.notizie;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import dev.kraken.journal.notizie.dto.Riassunto;
import dev.kraken.journal.notizie.dto.Riassunto.Fonte;

class LettoreRiassuntoTest {

    @TempDir
    Path cartella;

    @Test
    void senzaFileNonCeNessunRiassunto() {
        assertNull(lettore().leggi().scritto());
    }

    @Test
    void leggeIlFileEScartaILinkNonWeb() throws IOException {
        scrivi("""
                {"scritto":"2027-01-02T08:15:00Z","monete":[
                  {"coppia":"XBTEUR","tono":"NEGATIVO","testo":"Più uscite che entrate.",
                   "fonti":[{"nome":"Uno","link":"https://uno.example/a"},{"nome":"Due","link":"javascript:alert(1)"}]}]}
                """);

        Riassunto riassunto = lettore().leggi();

        assertEquals(Instant.parse("2027-01-02T08:15:00Z"), riassunto.scritto());
        assertEquals(Tono.NEGATIVO, riassunto.monete().getFirst().tono());
        assertEquals("Più uscite che entrate.", riassunto.monete().getFirst().testo());
        assertEquals(List.of(new Fonte("Uno", "https://uno.example/a")), riassunto.monete().getFirst().fonti());
    }

    @Test
    void unFileRottoSiDichiara() throws IOException {
        scrivi("{\"scritto\":");
        assertThrows(UncheckedIOException.class, () -> lettore().leggi());
    }

    private void scrivi(String testo) throws IOException {
        Files.writeString(cartella.resolve("riassunto.json"), testo);
    }

    private LettoreRiassunto lettore() {
        return new LettoreRiassunto(Jackson2ObjectMapperBuilder.json().build(),
                new ProprietaNotizie(7, 5, 30, cartella.resolve("riassunto.json").toString(), List.of(), Map.of()));
    }
}
