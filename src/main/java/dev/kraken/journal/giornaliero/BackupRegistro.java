package dev.kraken.journal.giornaliero;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Una copia datata del registro in una cartella sincronizzata (Google Drive). Il
 * registro e' fuori dal repository: senza copia, un disco rotto se lo porta via.
 *
 * La copia la fa H2 con BACKUP TO, non il file system: il database e' aperto
 * mentre l'app gira, e copiarne il file a mano puo' dare una copia incoerente.
 *
 * Non lancia mai: un backup mancato non deve far fallire il lavoro del mattino.
 * Se non riesce lo scrive nel log come WARN.
 */
@Component
public class BackupRegistro {

    private static final Logger log = LoggerFactory.getLogger(BackupRegistro.class);

    private final DataSource dataSource;
    private final Path radice;
    private final String cartella;
    private final ZoneId fuso;

    public BackupRegistro(DataSource dataSource,
                          @Value("${backup.radice}") String radice,
                          @Value("${backup.cartella}") String cartella,
                          @Value("${giornaliero.fuso}") String fuso) {
        this.dataSource = dataSource;
        this.radice = Path.of(radice);
        this.cartella = cartella;
        this.fuso = ZoneId.of(fuso);
    }

    /** @return il file scritto, vuoto se il backup non e' riuscito. */
    public Optional<Path> esegui() {
        // La radice non si crea: una cartella "Drive" inventata qui
        // resterebbe sullo stesso disco, e sembrerebbe un backup senza esserlo.
        if (!Files.isDirectory(radice)) {
            log.warn("Backup del registro NON fatto: la cartella {} non esiste", radice);
            return Optional.empty();
        }
        Path provvisorio = null;
        try {
            Path destinazione = Files.createDirectories(radice.resolve(cartella))
                    .resolve("registro_" + LocalDate.now(fuso) + ".zip");
            // H2 scrive prima sul disco locale: se fallisce, la copia gia' fatta
            // oggi resta intatta.
            provvisorio = Files.createTempFile("registro", ".zip");
            try (var connessione = dataSource.getConnection();
                 var comando = connessione.prepareStatement("BACKUP TO ?")) {
                comando.setString(1, provvisorio.toString());
                comando.execute();
            }
            // Copia e non spostamento: fra dischi diversi Java sposta anche i
            // permessi, e il disco di Google Drive puo' non accettarli.
            Files.copy(provvisorio, destinazione, StandardCopyOption.REPLACE_EXISTING);
            log.info("Backup del registro: {}", destinazione);
            return Optional.of(destinazione);
        } catch (IOException | SQLException | RuntimeException e) {
            log.warn("Backup del registro NON fatto", e);
            return Optional.empty();
        } finally {
            elimina(provvisorio);
        }
    }

    private static void elimina(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.debug("File provvisorio non eliminato: {}", file, e);
        }
    }
}
