package dev.kraken.journal.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;

import dev.kraken.journal.calcolatore.dto.RichiestaValutazione;
import dev.kraken.journal.registro.dto.NuovaOperazione;

import tools.jackson.databind.json.JsonMapper;

/** Legge le richieste con le impostazioni vere di application.yml. */
@SpringBootTest(classes = JacksonAutoConfiguration.class)
class CampiFacoltativiTest {

    @Autowired
    JsonMapper mapper;

    @Test
    void senzaObiettivoIlCalcolatoreRiceveZero() {
        RichiestaValutazione richiesta = mapper.readValue("""
                {"capitale":203,"rischioPercentuale":1,"verso":"ACQUISTO","entrata":100,"stop":93,
                 "commissioneEntrata":0.4,"commissioneUscita":0.4}
                """, RichiestaValutazione.class);
        assertEquals(0, richiesta.obiettivo());
    }

    @Test
    void senzaRealeLOperazioneEDiCarta() {
        NuovaOperazione nuova = mapper.readValue("""
                {"coppia":"ETHEUR","trigger":"BREAKOUT_20_GIORNI","entrata":2500,"stop":2300,"obiettivo":3000,
                 "motivo":"prova"}
                """, NuovaOperazione.class);
        assertFalse(nuova.reale());
        assertEquals(0, nuova.quantita());
    }
}
