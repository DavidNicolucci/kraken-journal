package dev.kraken.journal.giornaliero;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.zip.ZipInputStream;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Un backup conta solo se si riapre: il test lo ripristina e rilegge i dati. */
class BackupRegistroTest {

    @TempDir
    Path temp;

    private final JdbcDataSource database = new JdbcDataSource();

    @BeforeEach
    void apri() throws SQLException {
        database.setURL("jdbc:h2:file:" + temp.resolve("dati/registro").toAbsolutePath() + ";DB_CLOSE_DELAY=-1");
        database.setUser("sa");
        database.setPassword("");
        esegui("CREATE TABLE operazione(id INT)");
        esegui("INSERT INTO operazione VALUES (1)");
    }

    @AfterEach
    void chiudi() throws SQLException {
        esegui("SHUTDOWN");
    }

    @Test
    void laCopiaDelGiornoSiRiapreEContieneGliUltimiDati() throws Exception {
        Path radice = Files.createDirectory(temp.resolve("OneDrive"));
        var backup = new BackupRegistro(database, radice.toString(), "Backup/kraken-journal", "Europe/Rome");

        backup.esegui().orElseThrow();
        esegui("INSERT INTO operazione VALUES (2)");
        Path file = backup.esegui().orElseThrow();

        try (var copie = Files.list(file.getParent())) {
            assertEquals(1, copie.count(), "due lavori nello stesso giorno lasciano una copia sola");
        }
        Path ripristino = Files.createDirectory(temp.resolve("ripristino"));
        try (var zip = new ZipInputStream(Files.newInputStream(file))) {
            assertEquals("registro.mv.db", zip.getNextEntry().getName());
            Files.copy(zip, ripristino.resolve("registro.mv.db"));
        }
        try (var c = DriverManager.getConnection(
                "jdbc:h2:file:" + ripristino.resolve("registro").toAbsolutePath(), "sa", "");
             var righe = c.createStatement().executeQuery("SELECT COUNT(*) FROM operazione")) {
            assertTrue(righe.next());
            assertEquals(2, righe.getInt(1));
        }
    }

    @Test
    void senzaOneDriveNonCreaUnaCartellaFintaENonLancia() {
        Path radice = temp.resolve("OneDrive");

        assertTrue(new BackupRegistro(database, radice.toString(), "Backup", "Europe/Rome").esegui().isEmpty());
        assertFalse(Files.exists(radice));
    }

    private void esegui(String sql) throws SQLException {
        try (var c = database.getConnection(); var s = c.createStatement()) {
            s.execute(sql);
        }
    }
}
