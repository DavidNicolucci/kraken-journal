package dev.kraken.journal.notizie;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import dev.kraken.journal.notizie.ProprietaNotizie.Sito;
import dev.kraken.journal.notizie.dto.Notizia;

/** Scarica il feed RSS di un sito e ne legge titoli, indirizzi e date. */
@Component
public class LettoreRss {

    /** Un feed arriva da fuori: con i DOCTYPE vietati non puo' far leggere file del computer. */
    private static final String VIETA_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";

    private final RestClient restClient;

    public LettoreRss(RestClient notizieRestClient) {
        this.restClient = notizieRestClient;
    }

    public List<Notizia> leggi(Sito sito) {
        byte[] xml = restClient.get().uri(URI.create(sito.indirizzo())).retrieve().body(byte[].class);
        if (xml == null) {
            throw new IllegalStateException("risposta vuota");
        }
        NodeList voci = apri(xml).getElementsByTagName("item");
        List<Notizia> notizie = new ArrayList<>();
        for (int i = 0; i < voci.getLength(); i++) {
            Element voce = (Element) voci.item(i);
            String titolo = testo(voce, "title");
            String link = testo(voce, "link");
            Instant pubblicata = data(testo(voce, "pubDate"));
            // Il link finisce in un href della pagina: solo indirizzi web.
            if (!titolo.isEmpty() && link.startsWith("https://") && pubblicata != null) {
                notizie.add(new Notizia(titolo, link, sito.nome(), pubblicata));
            }
        }
        return notizie;
    }

    private static Document apri(byte[] xml) {
        try {
            DocumentBuilderFactory fabbrica = DocumentBuilderFactory.newInstance();
            fabbrica.setFeature(VIETA_DOCTYPE, true);
            return fabbrica.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        } catch (Exception e) {
            throw new IllegalStateException("il feed non si legge: " + e.getMessage(), e);
        }
    }

    private static String testo(Element voce, String nome) {
        NodeList trovati = voce.getElementsByTagName(nome);
        return trovati.getLength() == 0 ? "" : trovati.item(0).getTextContent().strip();
    }

    /** @return null se la data manca o non si legge: quella notizia si salta. */
    private static Instant data(String testo) {
        try {
            return ZonedDateTime.parse(testo, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
