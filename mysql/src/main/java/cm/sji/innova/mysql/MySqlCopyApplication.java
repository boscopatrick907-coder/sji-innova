package cm.sji.innova.mysql;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

/**
 * {@code java -jar innova-mysql.jar <shop folder>} copies the shop to MySQL.
 * Settings come from CELLA_MYSQL_URL, CELLA_MYSQL_USER and CELLA_MYSQL_PASSWORD. Without the last one the
 * password is asked for, so it is never written in the command.
 */
public final class MySqlCopyApplication {
    static final String DEFAULT_URL = "jdbc:mysql://localhost:3306/cella?createDatabaseIfNotExist=true";

    private MySqlCopyApplication() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 1) {
            System.err.println("Usage: java -jar innova-mysql.jar <shop folder>");
            System.exit(2);
        }
        try {
            Path folder = Path.of(arguments[0]);
            Path shopFile = folder.resolve("shop-id.txt");
            if (!Files.isRegularFile(shopFile)) throw new IllegalArgumentException("No Cella shop in this folder: " + folder);
            UUID shopId = UUID.fromString(Files.readString(shopFile).strip());
            Map<String, String> settings = System.getenv();
            try (var shop = MySqlCopy.openShop(folder.resolve("cella.db"));
                 var mysql = DriverManager.getConnection(settings.getOrDefault("CELLA_MYSQL_URL", DEFAULT_URL),
                         settings.getOrDefault("CELLA_MYSQL_USER", "root"), password(settings))) {
                System.out.println("Connected to " + mysql.getMetaData().getDatabaseProductName() + " "
                        + mysql.getMetaData().getDatabaseProductVersion());
                MySqlCopy.copy(shop, mysql, shopId)
                        .forEach((table, rows) -> System.out.printf("%-24s %6d%n", table, rows));
                System.out.println("Copy finished and checked. The shop's own file was not changed.");
            }
        } catch (SQLException | IllegalArgumentException | IllegalStateException failure) {
            System.err.println("The copy was not made: " + failure.getMessage());
            System.exit(1);
        }
    }

    private static String password(Map<String, String> settings) {
        String given = settings.get("CELLA_MYSQL_PASSWORD");
        if (given != null) return given;
        if (System.console() == null) throw new IllegalArgumentException("Set CELLA_MYSQL_PASSWORD first.");
        return new String(System.console().readPassword("MySQL password: "));
    }
}
