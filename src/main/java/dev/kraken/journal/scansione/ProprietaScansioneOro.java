package dev.kraken.journal.scansione;

import java.util.List;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * La scansione dell'oro: le stesse regole della scansione crypto, con una
 * watchlist sua e i controlli che decidono l'idoneita'.
 *
 * Non ripete le soglie: le prende da ProprietaScansione, cosi' un ritocco al
 * metodo vale per entrambe e le due scansioni non possono divergere.
 *
 * Su Kraken spot XAU/USD non esiste: l'oro si scambia come token (PAXG).
 *
 * @param watchlist coppie dell'oro da esaminare.
 * @param controlliAttivi i controlli che decidono. In application.yml
 *        LIQUIDITA e' spenta per scelta: il volume di PAXGUSD oscilla molto
 *        fra i giorni feriali e il fine settimana.
 */
@ConfigurationProperties(prefix = "scansione-oro")
public record ProprietaScansioneOro(List<String> watchlist, Set<Controllo> controlliAttivi) {

    /** Le regole della scansione crypto con watchlist e controlli dell'oro. */
    public ProprietaScansione applicataA(ProprietaScansione regole) {
        return new ProprietaScansione(watchlist, regole.volumeMinimo(), regole.distanzaMassimaDallaMedia(),
                regole.ampiezzaStopMinima(), regole.ampiezzaStopMassima(), regole.multiploObiettivo(),
                regole.capitale(), regole.rischioPerOperazione(), regole.giorniMinimoStop(), regole.margineStop(),
                regole.giorniTimeStop(), regole.registrazioniPerGiudizio(), regole.posizioniMassime(),
                regole.tipoOrdine(), regole.giorniBreakout(), regole.multiploVolumeBreakout(), controlliAttivi);
    }
}
