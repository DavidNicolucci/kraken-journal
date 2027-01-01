package dev.kraken.journal.notizie;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import dev.kraken.journal.notizie.ProprietaNotizie.Sito;
import dev.kraken.journal.notizie.dto.NotizieMoneta;
import dev.kraken.journal.notizie.dto.RispostaNotizie;
import dev.kraken.journal.scansione.ProprietaScansione;
import dev.kraken.journal.scansione.TipoOrdine;

class ServizioNotizieTest {

    private static final String PRIMO = "https://primo.example/rss";
    private static final String SECONDO = "https://secondo.example/rss";

    private final RestClient.Builder costruttore = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(costruttore).build();

    @Test
    void trovaSoloParoleIntereConLeMaiuscoleGiuste() {
        rispondi(PRIMO, feed(voce("Zcash nears $1K, links to Solana", 1), voce("NEAR’s new upgrade", 2)));

        RispostaNotizie risposta = servizio(List.of(PRIMO)).notizie();

        assertEquals(List.of("NEAR’s new upgrade"), titoli(risposta, "NEAREUR"));
        assertEquals(List.of("Zcash nears $1K, links to Solana"), titoli(risposta, "ZECEUR"));
        assertTrue(titoli(risposta, "LINKEUR").isEmpty());
    }

    @Test
    void mostraLePiuRecentiEDiceQuanteSono() {
        rispondi(PRIMO, feed(voce("Zcash tre", 30), voce("Zcash uno", 1), voce("Zcash due", 2), voce("Zcash vecchia", 24 * 8)));

        RispostaNotizie risposta = servizio(List.of(PRIMO)).notizie();

        assertEquals(List.of("Zcash uno", "Zcash due"), titoli(risposta, "ZECEUR"));
        assertEquals(3, moneta(risposta, "ZECEUR").trovate(), "quella di otto giorni fa non conta");
    }

    @Test
    void unSitoCheNonRispondeSiDichiaraENonFermaGliAltri() {
        server.expect(requestTo(PRIMO)).andRespond(withServerError());
        rispondi(SECONDO, feed(voce("Zcash uno", 1)));

        RispostaNotizie risposta = servizio(List.of(PRIMO, SECONDO)).notizie();

        assertEquals(List.of(PRIMO), risposta.sitiNonRaggiunti());
        assertEquals(List.of("Zcash uno"), titoli(risposta, "ZECEUR"));
    }

    @Test
    void laSecondaAperturaNonRichiamaIlSito() {
        rispondi(PRIMO, feed(voce("Zcash uno", 1)));
        ServizioNotizie servizio = servizio(List.of(PRIMO));

        servizio.notizie();
        assertEquals(List.of("Zcash uno"), titoli(servizio.notizie(), "ZECEUR"));
        server.verify();
    }

    @Test
    void saltaLinkNonWebEDateIllegibili() {
        rispondi(PRIMO, feed(
                "<item><title>Zcash finta</title><link>javascript:alert(1)</link><pubDate>" + data(1) + "</pubDate></item>",
                "<item><title>Zcash senza data</title><link>https://primo.example/a</link><pubDate>ieri</pubDate></item>",
                voce("Zcash buona", 1)));

        assertEquals(List.of("Zcash buona"), titoli(servizio(List.of(PRIMO)).notizie(), "ZECEUR"));
    }

    @Test
    void rifiutaUnFeedConDoctype() {
        rispondi(PRIMO, "<!DOCTYPE rss [<!ENTITY file SYSTEM \"file:///etc/passwd\">]><rss><channel><item><title>Zcash &file;</title></item></channel></rss>");

        assertEquals(List.of(PRIMO), servizio(List.of(PRIMO)).notizie().sitiNonRaggiunti());
    }

    private ServizioNotizie servizio(List<String> indirizzi) {
        List<String> coppie = List.of("ZECEUR", "NEAREUR", "LINKEUR");
        var scansione = new ProprietaScansione(coppie, 1, 12, 5, 10, 2, 200, 1, 5, 0.5, 15, 15, 2,
                TipoOrdine.LIMITE, 20, 1.5, null);
        var notizie = new ProprietaNotizie(7, 2, 30, "assente.json", indirizzi.stream().map(i -> new Sito(i, i)).toList(),
                Map.of("ZECEUR", List.of("Zcash", "ZEC"), "NEAREUR", List.of("NEAR"), "LINKEUR", List.of("Chainlink", "LINK")));
        return new ServizioNotizie(new LettoreRss(costruttore.build()), notizie, scansione);
    }

    private void rispondi(String indirizzo, String xml) {
        server.expect(requestTo(indirizzo)).andRespond(withSuccess(xml.getBytes(StandardCharsets.UTF_8), MediaType.APPLICATION_XML));
    }

    private static String feed(String... voci) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>Sito</title>"
                + String.join("", voci) + "</channel></rss>";
    }

    private static String voce(String titolo, int oreFa) {
        return "<item><title>" + titolo + "</title><link><![CDATA[https://primo.example/a?x=1&y=2]]></link><pubDate>"
                + data(oreFa) + "</pubDate></item>";
    }

    private static String data(int oreFa) {
        return DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.now().minus(Duration.ofHours(oreFa)).atOffset(ZoneOffset.UTC));
    }

    private static NotizieMoneta moneta(RispostaNotizie risposta, String coppia) {
        return risposta.monete().stream().filter(m -> m.coppia().equals(coppia)).findFirst().orElseThrow();
    }

    private static List<String> titoli(RispostaNotizie risposta, String coppia) {
        return moneta(risposta, coppia).notizie().stream().map(n -> n.titolo()).toList();
    }
}
