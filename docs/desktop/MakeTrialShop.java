import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.persistence.SqliteProductPhotoRepository;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductFamily;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.product.photo.ProductPhotoService;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.desktop.shell.AppContext;
import cm.sji.innova.desktop.shell.AppContextLoader;
import cm.sji.innova.desktop.shell.DataFolderCoordinator;
import cm.sji.innova.desktop.shell.LocalAppData;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import javax.imageio.ImageIO;

/**
 * Makes a disposable shop for the OFF-03d3 checks by hand. Never a real shop: it only writes into a folder that
 * is new or empty.
 *
 * <pre>java -cp cella.jar MakeTrialShop.java FOLDER [BIG_PHOTOS]</pre>
 *
 * BIG_PHOTOS adds that many products, each with a photo of about 5 MB that a ZIP cannot make smaller, so that a
 * backup lasts long enough to pull a USB key out, or is too big for a nearly full key.
 */
public class MakeTrialShop {
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2) {
            System.err.println("Usage: MakeTrialShop FOLDER [BIG_PHOTOS]");
            System.exit(2);
        }
        Path folder = Path.of(args[0]).toAbsolutePath();
        int bigPhotos = args.length == 2 ? Integer.parseInt(args[1]) : 0;
        if (Files.exists(folder)) {
            try (var inside = Files.list(folder)) {
                if (inside.findAny().isPresent()) {
                    System.err.println("Refused: " + folder + " is not empty. Give a new folder.");
                    System.exit(2);
                }
            }
        }

        LocalAppData location = new LocalAppData(folder);
        Path pictures = Files.createTempDirectory("trial-pictures");
        try (DataFolderCoordinator.Membership open = DataFolderCoordinator.forFolder(location).join()) {
            AppContext shop = AppContextLoader.load(location);
            UUID id = shop.shopId();
            UUID here = shop.deviceId();
            SqliteDatabase database = new SqliteDatabase(location.databaseFile());
            ProductFamilyService families = new ProductFamilyService(new SqliteProductFamilyRepository(database), shop.products());
            ProductPhotoService photos = new ProductPhotoService(new SqliteProductPhotoRepository(database), location.directory());

            ProductFamily riz = families.create(id, "Riz", "Céréales");
            Product basmati5 = families.createVariant(id, riz.id(), "Basmati 5 kg", 4_500, "BAS-5", 3_800L, null, "bag", Map.of("poids", "5 kg"));
            Product basmati25 = families.createVariant(id, riz.id(), "Basmati 25 kg", 21_000, "BAS-25", 18_500L, null, "bag", Map.of("poids", "25 kg"));
            Product loose = families.createVariant(id, riz.id(), "Riz local en vrac", 600, "VRAC", 450L, null, "kg", Map.of());
            Product oil = shop.products().create(id, "Huile 1 L", 1_200, "HUI-1", 950L, "Épicerie", "litre", Map.of());
            photos.setPhoto(id, basmati5.id(), label(pictures.resolve("basmati-5.png"), "5 kg", new Color(0x2E7D5B)));
            photos.setPhoto(id, basmati25.id(), label(pictures.resolve("basmati-25.png"), "25 kg", new Color(0xB4562B)));

            shop.stock().receive(UUID.randomUUID(), id, basmati5.id(), here, 40_000, "Livraison 1");
            shop.stock().receive(UUID.randomUUID(), id, basmati25.id(), here, 12_000, "Livraison 1");
            shop.stock().receive(UUID.randomUUID(), id, loose.id(), here, 50_000, "Livraison 1");
            shop.stock().receive(UUID.randomUUID(), id, oil.id(), here, 20_000, "Livraison 1");
            shop.stock().adjust(UUID.randomUUID(), id, basmati25.id(), here, -1_000, "Sac déchiré");
            shop.stock().setMinimum(id, basmati5.id(), 10_000);
            shop.stock().setMinimum(id, basmati25.id(), 3_000);
            shop.stock().setMinimum(id, loose.id(), 50_000);

            shop.sales().makeCashSale(UUID.randomUUID(), id, here, "REC-1",
                    List.of(new SaleItemRequest(basmati5.id(), 3_000), new SaleItemRequest(loose.id(), 2_500)));
            shop.sales().makeCashSale(UUID.randomUUID(), id, here, "REC-2",
                    List.of(new SaleItemRequest(basmati25.id(), 1_000), new SaleItemRequest(oil.id(), 2_000)));
            UUID mistake = UUID.randomUUID();
            shop.sales().makeCashSale(mistake, id, here, "REC-3", List.of(new SaleItemRequest(basmati5.id(), 2_000)));
            shop.sales().voidCashSale(UUID.randomUUID(), id, mistake, here, UUID.randomUUID(), "Erreur de caisse");

            Random random = new Random(20261222);
            for (int i = 1; i <= bigPhotos; i++) {
                Product product = shop.products().create(id, "Grande photo " + i, 1_000);
                photos.setPhoto(id, product.id(), noise(pictures.resolve("big.png"), random));
                if (i % 10 == 0) System.out.println("  " + i + " of " + bigPhotos + " big photos");
            }

            System.out.println("Shop made in " + folder);
            for (Product product : List.of(basmati5, basmati25, loose, oil)) {
                System.out.println("  " + product.name() + ": " + shop.stock().current(id, product.id()).quantityMilli() / 1000.0 + " " + product.unit());
            }
            System.out.println("  Products: " + (4 + bigPhotos) + ", sales: " + shop.sales().listSales(id).size() + ", photos: " + (2 + bigPhotos));
        } finally {
            try (var files = Files.list(pictures)) {
                for (Path file : files.toList()) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(pictures);
        }
    }

    private static Path label(Path file, String text, Color color) throws Exception {
        BufferedImage image = new BufferedImage(480, 480, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(color);
        g.fillRect(0, 0, 480, 480);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 120));
        g.drawString(text, (480 - g.getFontMetrics().stringWidth(text)) / 2, 280);
        g.dispose();
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    private static Path noise(Path file, Random random) throws Exception {
        BufferedImage image = new BufferedImage(1280, 1280, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 1280; y++) for (int x = 0; x < 1280; x++) image.setRGB(x, y, random.nextInt(1 << 24));
        ImageIO.write(image, "png", file.toFile());
        return file;
    }
}
