package dev.kraken.journal.kraken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import dev.kraken.journal.config.KrakenProperties;

class KrakenClientTest {

    private static final String SEGRETO =
            "kQH5HW/8p1uGOVjbgWA7FunAmGO8lsSUXNsu3eow76sz84Q18fWxnyRzBHCd3pd5nE9qa99HAZtuZuj6F1huXg==";

    private static final String LIMITE_SUPERATO = """
            {"error":["EAPI:Rate limit exceeded"]}
            """;

    private static final String UN_TRADE = """
            {"error":[],"result":{"count":1,"trades":{"T1":{
              "ordertxid":"O1","pair":"XXBTZUSD","time":1758153600.5,"type":"buy",
              "ordertype":"limit","price":"100","cost":"100","fee":"0.4","vol":"1","margin":"0"}}}}
            """;

    @Test
    void ritentaQuandoKrakenRifiutaPerFrequenzaEFirmaDiNuovo() {
        RestClient.Builder costruttore = RestClient.builder().baseUrl("https://api.kraken.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(costruttore).build();
        List<String> firme = new ArrayList<>();
        server.expect(requestTo("https://api.kraken.com/0/private/TradesHistory"))
                .andExpect(r -> firme.add(r.getHeaders().getFirst("API-Sign")))
                .andRespond(withSuccess(LIMITE_SUPERATO, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.kraken.com/0/private/TradesHistory"))
                .andExpect(r -> firme.add(r.getHeaders().getFirst("API-Sign")))
                .andRespond(withSuccess(UN_TRADE, MediaType.APPLICATION_JSON));

        var proprieta = new KrakenProperties("https://api.kraken.com", "chiave", SEGRETO);
        var client = new KrakenClient(costruttore.build(), new KrakenSigner(proprieta), proprieta, Duration.ZERO);

        var trade = client.fetchTrades(Instant.parse("2026-09-01T00:00:00Z"), Instant.parse("2026-09-24T00:00:00Z"));

        assertEquals(1, trade.voci().size());
        assertTrue(trade.completo());
        assertNotEquals(firme.get(0), firme.get(1), "un nonce riusato verrebbe rifiutato da Kraken");
        server.verify();
    }

    /**
     * Due journal chiesti insieme (30 g e subito 1 anno): le chiamate private
     * devono arrivare a Kraken una alla volta, altrimenti la seconda puo'
     * superare la prima e il suo nonce piu' basso viene rifiutato.
     */
    @Test
    void leChiamatePrivateNonSiSovrappongono() throws Exception {
        AtomicInteger inCorso = new AtomicInteger();
        AtomicInteger massimo = new AtomicInteger();
        RestClient restClient = RestClient.builder().baseUrl("https://api.kraken.com")
                .requestInterceptor((richiesta, corpo, esecuzione) -> {
                    massimo.accumulateAndGet(inCorso.incrementAndGet(), Math::max);
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    inCorso.decrementAndGet();
                    var risposta = new MockClientHttpResponse(UN_TRADE.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
                    risposta.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    return risposta;
                })
                .build();
        var proprieta = new KrakenProperties("https://api.kraken.com", "chiave", SEGRETO);
        var client = new KrakenClient(restClient, new KrakenSigner(proprieta), proprieta, Duration.ZERO);

        try (var esecutore = Executors.newFixedThreadPool(2)) {
            var primo = esecutore.submit(() -> client.fetchTrades(Instant.EPOCH, Instant.parse("2026-09-24T00:00:00Z")));
            var secondo = esecutore.submit(() -> client.fetchTrades(Instant.EPOCH, Instant.parse("2026-09-24T00:00:00Z")));
            primo.get();
            secondo.get();
        }

        assertEquals(1, massimo.get());
    }

    /** Un log.info delle proprieta' non deve stampare chiave e segreto. */
    @Test
    void leProprietaNonMostranoChiaveESegreto() {
        String testo = new KrakenProperties(null, "chiave-vera", SEGRETO).toString();

        assertFalse(testo.contains("chiave-vera") || testo.contains(SEGRETO), testo);
        assertTrue(testo.contains("https://api.kraken.com"));
    }

    private static final String UNA_RIGA_DEL_LEDGER = """
            {"error":[],"result":{"count":1,"ledger":{"L1":{
              "refid":"TAPP1","time":1758153600.5,"type":"receive","subtype":"","aclass":"currency",
              "asset":"SOL","amount":"0.2000","fee":"0.0000","balance":"0.2000"}}}}
            """;

    private static final String UN_TRADE_MAKER = """
            {"error":[],"result":{"count":1,"trades":{"T1":{
              "ordertxid":"O1","pair":"XXBTZUSD","time":1758153600.5,"type":"buy","ordertype":"limit",
              "price":"100","cost":"100","fee":"0.4","vol":"1","margin":"0","maker":true}}}}
            """;

    @Test
    void leggeIlLedgerELaTariffaDiOgniTrade() {
        RestClient.Builder costruttore = RestClient.builder().baseUrl("https://api.kraken.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(costruttore).build();
        server.expect(requestTo("https://api.kraken.com/0/private/Ledgers"))
                .andRespond(withSuccess(UNA_RIGA_DEL_LEDGER, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.kraken.com/0/private/TradesHistory"))
                .andRespond(withSuccess(UN_TRADE_MAKER, MediaType.APPLICATION_JSON));

        var proprieta = new KrakenProperties("https://api.kraken.com", "chiave", SEGRETO);
        var client = new KrakenClient(costruttore.build(), new KrakenSigner(proprieta), proprieta, Duration.ZERO);
        Instant da = Instant.EPOCH;
        Instant a = Instant.parse("2026-09-24T00:00:00Z");

        var ledger = client.fetchLedger(da, a).voci();
        var trade = client.fetchTrades(da, a).voci();

        assertEquals(1, ledger.size());
        assertEquals("receive", ledger.get(0).type());
        assertEquals("TAPP1", ledger.get(0).refid());
        assertEquals(Boolean.TRUE, trade.get(0).maker());
        server.verify();
    }

    /** I nomi dei campi e i numeri fra virgolette sono quelli della documentazione di Kraken. */
    @Test
    void leggeLeTariffeDelConto() {
        RestClient.Builder costruttore = RestClient.builder().baseUrl("https://api.kraken.com");
        MockRestServiceServer server = MockRestServiceServer.bindTo(costruttore).build();
        server.expect(requestTo("https://api.kraken.com/0/private/TradeVolume")).andRespond(withSuccess("""
                {"error":[],"result":{"currency":"ZUSD","volume":"120.5",
                  "fees":{"XXBTZEUR":{"fee":"0.8000","minfee":"0.0500","maxfee":"0.8000","nextfee":"0.6000"}},
                  "fees_maker":{"XXBTZEUR":{"fee":"0.4000","minfee":"0.0000","maxfee":"0.4000","nextfee":"0.3000"}}}}
                """, MediaType.APPLICATION_JSON));
        var proprieta = new KrakenProperties("https://api.kraken.com", "chiave", SEGRETO);
        var client = new KrakenClient(costruttore.build(), new KrakenSigner(proprieta), proprieta, Duration.ZERO);

        var tariffe = client.fetchTariffe("XBTEUR");

        assertEquals(0.8, tariffe.fees().get("XXBTZEUR").fee());
        assertEquals(0.4, tariffe.feesMaker().get("XXBTZEUR").fee());
        server.verify();
    }
}
