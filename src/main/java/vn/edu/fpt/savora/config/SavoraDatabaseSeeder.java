package vn.edu.fpt.savora.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.entity.*;
import vn.edu.fpt.savora.enums.*;
import vn.edu.fpt.savora.repository.*;
import vn.edu.fpt.savora.security.util.PasswordUtils;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/**
 * Automatic database seeder for cloud deployments (e.g. Render) when database starts empty.
 * Does nothing if tables and roles are already populated (e.g. local MySQL).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SavoraDatabaseSeeder implements CommandLineRunner {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final DishRepository dishRepository;
    private final DiningTableRepository diningTableRepository;
    private final VoucherRepository voucherRepository;
    private final ReservationRepository reservationRepository;
    private final RestaurantOrderRepository restaurantOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final ReviewRepository reviewRepository;
    private final DataSource dataSource;

    @Override
    @Transactional
    public void run(String... args) {
        ensureReviewsTableCompatible();
        ensureTableQrTokensPopulated();
        if (diningTableRepository.count() > 0 && dishRepository.count() > 0) {
            ensureLuxuryDishesSeeded();
            return;
        }
        log.info("[SavoraDatabaseSeeder] Empty database detected — seeding default Savora Fine Dining data...");

        // 1. Roles (IDs 1..4: ADMIN, CUSTOMER, STAFF, CHEF)
        Role adminRole = ensureRole("ADMIN", "Restaurant Administrator & Manager");
        Role customerRole = ensureRole("CUSTOMER", "Online & Dine-in Customer");
        Role staffRole = ensureRole("STAFF", "Waiter & Cashier Service Staff");
        Role chefRole = ensureRole("CHEF", "Executive Kitchen Chef");

        // 2. Default Accounts (password: 123456)
        String hash = PasswordUtils.hashPassword("123456");
        User admin = ensureUser("Admin", "Savora", "admin@savora.vn", "0901000001", hash, adminRole);
        User customer = ensureUser("Minh", "Nguyen", "customer@savora.vn", "0901000002", hash, customerRole);
        User staff = ensureUser("Waiter", "Minh Anh", "staff@savora.vn", "0901000003", hash, staffRole);
        ensureUser("Chef", "Hoang Le", "chef@savora.vn", "0901000004", hash, chefRole);

        // 3. Categories
        Category catStarters = categoryRepository.save(Category.builder()
                .categoryName("Starters & Salads")
                .description("Appetizers, organic salads & artisan soups")
                .displayOrder(1).isActive(true).build());
        Category catSteaks = categoryRepository.save(Category.builder()
                .categoryName("Prime Steaks & Seafood")
                .description("Imported steaks & fresh ocean seafood")
                .displayOrder(2).isActive(true).build());
        Category catHotpot = categoryRepository.save(Category.builder()
                .categoryName("Hotpot & Grill")
                .description("Signature table-side hotpot and charcoal grill")
                .displayOrder(3).isActive(true).build());
        Category catDesserts = categoryRepository.save(Category.builder()
                .categoryName("Artisan Desserts")
                .description("Handcrafted European pastries & desserts")
                .displayOrder(4).isActive(true).build());
        Category catDrinks = categoryRepository.save(Category.builder()
                .categoryName("Wines & Cocktails")
                .description("Sommelier-selected wines & signature mocktails")
                .displayOrder(5).isActive(true).build());

        // 4. Dishes
        Dish dSalmon = dishRepository.save(Dish.builder()
                .category(catStarters)
                .dishName("Pan-Seared Norwegian Salmon Salad")
                .description("Pan-seared Norwegian salmon fillet served over organic Da Lat greens with passion fruit vinaigrette.")
                .price(BigDecimal.valueOf(175000))
                .discountPrice(BigDecimal.valueOf(149000))
                .thumbnailUrl("https://images.unsplash.com/photo-1546069901-ba9599a7e63c?auto=format&fit=crop&w=900&q=80")
                .isSignature(true).preparationTimeMinutes(10).status(DishStatus.AVAILABLE).build());

        Dish dSteak = dishRepository.save(Dish.builder()
                .category(catSteaks)
                .dishName("Lava-Stone Grilled Australian Tenderloin (250g)")
                .description("Prime grass-fed Australian beef tenderloin grilled medium-rare, served with truffle mash and peppercorn jus.")
                .price(BigDecimal.valueOf(420000))
                .discountPrice(BigDecimal.valueOf(389000))
                .thumbnailUrl("https://images.unsplash.com/photo-1544025162-d76694265947?auto=format&fit=crop&w=900&q=80")
                .isSignature(true).preparationTimeMinutes(18).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catSteaks)
                .dishName("Oven-Baked Spiny Lobster with Mozzarella")
                .description("Whole Nha Trang spiny lobster baked with aged mozzarella, garlic herb butter, and artisanal sourdough.")
                .price(BigDecimal.valueOf(690000))
                .discountPrice(BigDecimal.valueOf(650000))
                .thumbnailUrl("https://images.unsplash.com/photo-1559737558-2f5a35f4523b?auto=format&fit=crop&w=900&q=80")
                .isSignature(true).preparationTimeMinutes(22).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catHotpot)
                .dishName("Savora Royal Seafood Hotpot Set")
                .description("Rich 12-hour bone & saffron broth served with tiger prawns, abalone, US beef brisket, and wild mushrooms.")
                .price(BigDecimal.valueOf(490000))
                .discountPrice(BigDecimal.valueOf(450000))
                .thumbnailUrl("https://images.unsplash.com/photo-1569718212165-3a8278d5f624?auto=format&fit=crop&w=900&q=80")
                .isSignature(true).preparationTimeMinutes(15).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catStarters)
                .dishName("French Pumpkin Velouté & Black Truffle")
                .description("Creamy roasted butternut squash soup finished with Italian black truffle oil and toasted brioche croutons.")
                .price(BigDecimal.valueOf(115000))
                .thumbnailUrl("https://images.unsplash.com/photo-1547592166-23ac45744acd?auto=format&fit=crop&w=900&q=80")
                .isSignature(false).preparationTimeMinutes(8).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catHotpot)
                .dishName("Smoky Rosemary BBQ Iberico Pork Ribs")
                .description("Slow-roasted Spanish Iberico ribs glazed with wild honey and rosemary smoky barbecue sauce.")
                .price(BigDecimal.valueOf(340000))
                .discountPrice(BigDecimal.valueOf(310000))
                .thumbnailUrl("https://images.unsplash.com/photo-1529193591184-b1d58069ecdd?auto=format&fit=crop&w=900&q=80")
                .isSignature(false).preparationTimeMinutes(20).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catDesserts)
                .dishName("Madagascar Vanilla Crème Brûlée")
                .description("Classic French custard infused with Madagascar vanilla bean, topped with caramelized raw cane sugar.")
                .price(BigDecimal.valueOf(95000))
                .thumbnailUrl("https://images.unsplash.com/photo-1470124182917-cc6e71b22ecc?auto=format&fit=crop&w=900&q=80")
                .isSignature(false).preparationTimeMinutes(7).status(DishStatus.AVAILABLE).build());

        dishRepository.save(Dish.builder()
                .category(catDrinks)
                .dishName("Hibiscus Berry Sparkling Mocktail")
                .description("House-brewed hibiscus tea infused with fresh Da Lat strawberries, mint, and sparkling mineral water.")
                .price(BigDecimal.valueOf(79000))
                .thumbnailUrl("https://images.unsplash.com/photo-1513558161293-cdaf765ed2fd?auto=format&fit=crop&w=900&q=80")
                .isSignature(false).preparationTimeMinutes(5).status(DishStatus.AVAILABLE).build());

        // 5. Dining Tables
        DiningTable t1 = diningTableRepository.save(DiningTable.builder()
                .tableCode("T1-B01").tableName("Table 01 — Window Side").area("1st Floor").capacity(2)
                .status(TableStatus.AVAILABLE).note("Romantic window-side table for two").build());
        diningTableRepository.save(DiningTable.builder()
                .tableCode("T1-B02").tableName("Table 02 — Main Hall").area("1st Floor").capacity(4)
                .status(TableStatus.AVAILABLE).note("Standard family booth (4 seats)").build());
        diningTableRepository.save(DiningTable.builder()
                .tableCode("T1-B03").tableName("Table 03 — Main Hall").area("1st Floor").capacity(4)
                .status(TableStatus.AVAILABLE).note("Cozy central dining table").build());
        DiningTable t4 = diningTableRepository.save(DiningTable.builder()
                .tableCode("T1-B04").tableName("Table 04 — Main Hall").area("1st Floor").capacity(4)
                .status(TableStatus.OCCUPIED).note("Near live piano stage (Birthday party sample)").build());
        DiningTable t2 = diningTableRepository.save(DiningTable.builder()
                .tableCode("T2-B01").tableName("Table 01 — Garden Terrace").area("2nd Floor").capacity(6)
                .status(TableStatus.RESERVED).note("Reserved for evening dining slot").build());
        diningTableRepository.save(DiningTable.builder()
                .tableCode("T2-B02").tableName("Table 02 — Garden Terrace").area("2nd Floor").capacity(8)
                .status(TableStatus.AVAILABLE).note("Spacious group dining table overlooking terrace").build());
        diningTableRepository.save(DiningTable.builder()
                .tableCode("VIP-01").tableName("VIP Lotus Private Suite").area("VIP Zone").capacity(12)
                .status(TableStatus.AVAILABLE).note("Private suite with projector & sound system").build());
        diningTableRepository.save(DiningTable.builder()
                .tableCode("VIP-02").tableName("VIP Royal Banquet Room").area("VIP Zone").capacity(16)
                .status(TableStatus.MAINTENANCE).note("Air-conditioning maintenance").build());

        // 6. Vouchers
        voucherRepository.save(Voucher.builder()
                .voucherCode("SAVORA10")
                .description("10% OFF total bill for online table reservations")
                .discountPercent(10)
                .maxDiscountAmount(BigDecimal.valueOf(200000))
                .minOrderValue(BigDecimal.valueOf(300000))
                .quantity(200)
                .startDate(LocalDateTime.now().minusMonths(1))
                .endDate(LocalDateTime.now().plusMonths(6))
                .status(VoucherStatus.ACTIVE).build());

        voucherRepository.save(Voucher.builder()
                .voucherCode("WELCOME50")
                .description("15% OFF first online table reservation (up to 150,000 VND for orders from 300,000 VND)")
                .discountPercent(15)
                .maxDiscountAmount(BigDecimal.valueOf(150000))
                .minOrderValue(BigDecimal.valueOf(300000))
                .quantity(150)
                .startDate(LocalDateTime.now().minusMonths(1))
                .endDate(LocalDateTime.now().plusMonths(6))
                .status(VoucherStatus.ACTIVE).build());

        Voucher vVip = voucherRepository.save(Voucher.builder()
                .voucherCode("VIPPARTY20")
                .description("20% OFF VIP Private Suite booking for birthday & corporate parties (up to 300,000 VND)")
                .discountPercent(20)
                .maxDiscountAmount(BigDecimal.valueOf(300000))
                .minOrderValue(BigDecimal.valueOf(500000))
                .quantity(80)
                .startDate(LocalDateTime.now().minusMonths(1))
                .endDate(LocalDateTime.now().plusMonths(6))
                .status(VoucherStatus.ACTIVE).build());

        // 7. Sample Reservation & Sample Paid Invoice for Admin Revenue Chart
        reservationRepository.save(Reservation.builder()
                .reservationCode("SAV-254251")
                .customer(customer)
                .customerName("Minh Nguyen")
                .customerPhone("0901000002")
                .customerEmail("customer@savora.vn")
                .diningTable(t2)
                .voucher(vVip)
                .preferredArea("2nd Floor")
                .occasion("Family Dining")
                .reservationDate(LocalDate.now())
                .reservationTime(LocalTime.of(19, 0))
                .durationMinutes(120)
                .endTime(LocalTime.of(21, 0))
                .adultCount(4).childCount(0).guestCount(4)
                .status(ReservationStatus.CONFIRMED).build());

        RestaurantOrder paidOrder = restaurantOrderRepository.save(RestaurantOrder.builder()
                .orderCode("ORD-SAV-993877")
                .customer(customer)
                .staff(staff)
                .diningTable(t1)
                .voucher(vVip)
                .orderType(OrderType.DINE_IN)
                .subtotalAmount(BigDecimal.valueOf(927000))
                .discountAmount(BigDecimal.valueOf(185400))
                .taxAmount(BigDecimal.ZERO)
                .totalAmount(BigDecimal.valueOf(741600))
                .status(OrderStatus.PAID)
                .closedAt(LocalDateTime.now())
                .build());

        orderItemRepository.saveAll(List.of(
                OrderItem.builder().order(paidOrder).dish(dSteak).quantity(2).unitPrice(BigDecimal.valueOf(389000)).itemStatus(OrderItemStatus.SERVED).build(),
                OrderItem.builder().order(paidOrder).dish(dSalmon).quantity(1).unitPrice(BigDecimal.valueOf(149000)).itemStatus(OrderItemStatus.SERVED).build()
        ));

        paymentRepository.save(Payment.builder()
                .order(paidOrder)
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .paymentStatus(PaymentStatus.PAID)
                .paidAmount(BigDecimal.valueOf(741600))
                .transactionRef("TXN-SAV-230653")
                .paidAt(LocalDateTime.now())
                .cashier(staff)
                .build());

        // 8. Sample Live Birthday Table Order on T1-B04 (for Admin Live Table Orders & Checkout Event Discount demo)
        Reservation birthdayRes = reservationRepository.save(Reservation.builder()
                .reservationCode("SAV-BDAY88")
                .customer(customer)
                .customerName("Linh Tran")
                .customerPhone("0902888999")
                .customerEmail("customer@savora.vn")
                .diningTable(t4)
                .preferredArea("1st Floor")
                .occasion("Birthday")
                .reservationDate(LocalDate.now())
                .reservationTime(LocalTime.now().withMinute(0).withSecond(0).withNano(0))
                .durationMinutes(120)
                .endTime(LocalTime.now().withMinute(0).withSecond(0).withNano(0).plusHours(2))
                .adultCount(4).childCount(0).guestCount(4)
                .specialRequest("Birthday cake dessert candle — 15% event discount active")
                .status(ReservationStatus.SEATED)
                .build());

        RestaurantOrder activeBirthdayOrder = restaurantOrderRepository.save(RestaurantOrder.builder()
                .orderCode("ORD-SAV-880104")
                .customer(customer)
                .staff(staff)
                .diningTable(t4)
                .reservation(birthdayRes)
                .eventOccasion("Birthday")
                .orderType(OrderType.DINE_IN)
                .subtotalAmount(BigDecimal.valueOf(538000))
                .discountAmount(BigDecimal.valueOf(80700))
                .taxAmount(BigDecimal.ZERO)
                .totalAmount(BigDecimal.valueOf(457300))
                .status(OrderStatus.SERVED)
                .note("Birthday Party at Table T1-B04 — 15% Event Discount")
                .build());

        orderItemRepository.saveAll(List.of(
                OrderItem.builder()
                        .order(activeBirthdayOrder)
                        .dish(dSteak)
                        .dishNameSnapshot(dSteak.getDishName())
                        .quantity(1)
                        .unitPrice(BigDecimal.valueOf(389000))
                        .itemStatus(OrderItemStatus.SERVED)
                        .build(),
                OrderItem.builder()
                        .order(activeBirthdayOrder)
                        .dish(dSalmon)
                        .dishNameSnapshot(dSalmon.getDishName())
                        .quantity(1)
                        .unitPrice(BigDecimal.valueOf(149000))
                        .itemStatus(OrderItemStatus.SERVED)
                        .build()
        ));

        if (reviewRepository.count() == 0) {
            reviewRepository.saveAll(List.of(
                    Review.builder()
                            .customer(customer)
                            .dish(dSteak)
                            .order(paidOrder)
                            .tableCode(t1.getTableCode())
                            .rating(5)
                            .comment("The Australian Tenderloin was cooked to perfection.")
                            .build(),
                    Review.builder()
                            .customer(customer)
                            .dish(dSalmon)
                            .order(paidOrder)
                            .tableCode(t1.getTableCode())
                            .rating(5)
                            .comment("Fresh Norwegian salmon salad with vibrant dressing.")
                            .build()
            ));
        }

        ensureLuxuryDishesSeeded();
        log.info("[SavoraDatabaseSeeder] Seeded Savora Fine Dining database successfully!");
    }

    /**
     * Đảm bảo 10 món ăn thượng hạng (Wagyu Kobe A5, Phở Bò Wagyu, Caviar, King Crab...)
     * và 3 đồ uống cao cấp (Bordeaux Grand Cru, Dom Pérignon Champagne, San Pellegrino)
     * luôn được bổ sung đầy đủ cả khi DB đã có dữ liệu sẵn trước đó.
     */
    private void ensureLuxuryDishesSeeded() {
        Category catStarters = ensureCategory("Starters & Salads", "Appetizers, organic salads & artisan soups", 1);
        Category catSteaks = ensureCategory("Prime Steaks & Seafood", "Imported steaks & fresh ocean seafood", 2);
        Category catHotpot = ensureCategory("Hotpot & Grill", "Signature table-side hotpot and charcoal grill", 3);
        Category catDesserts = ensureCategory("Artisan Desserts", "Handcrafted European pastries & desserts", 4);
        Category catDrinks = ensureCategory("Wines & Cocktails", "Sommelier-selected wines & signature mocktails", 5);

        int added = 0;
        // 10 Luxury Dishes (including Kobe A5 Wagyu & Phở Bò Wagyu)
        added += ensureDish(catSteaks, "Japanese Kobe A5 Wagyu Striploin (250g)",
                "Authentic BMS-11 Hyogo Japanese Kobe A5 Wagyu striploin seared to perfection, served with 24K gold leaf accent, roasted bone marrow, and black truffle jus.",
                3850000L, 3490000L, "/assets/images/dishes/kobe-a5-wagyu.jpg", true, 20);
        added += ensureDish(catHotpot, "Savora Royal Wagyu Beef Pho (Phở Bò Wagyu)",
                "24-hour roasted Wagyu bone & star anise consommé poured table-side over silky artisanal pho noodles, torched Japanese A5 Wagyu ribeye slices, and poached organic egg yolk.",
                680000L, 590000L, "/assets/images/dishes/wagyu-pho.jpg", true, 15);
        added += ensureDish(catStarters, "Imperial Beluga Caviar & Buckwheat Blini (30g)",
                "30g sustainably harvested Imperial Beluga caviar presented in a mother-of-pearl bowl over crushed ice with warm buckwheat blinis, crème fraîche, and gold-plated spoons.",
                4200000L, null, "/assets/images/dishes/beluga-caviar.jpg", true, 10);
        added += ensureDish(catStarters, "Pan-Seared French Rougié Foie Gras & Fig Compote",
                "Caramelized French Rougié duck foie gras medallions served on toasted truffle brioche with caramelized black fig compote and aged Tawny Port glaze.",
                790000L, 720000L, "/assets/images/dishes/foie-gras.jpg", true, 12);
        added += ensureDish(catStarters, "Bluefin Tuna Otoro Tartare & Périgord Black Truffle",
                "Hand-diced Japanese Hon-Maguro Otoro belly dressed in aged yuzu ponzu and olive oil, finished with freshly shaved Périgord black truffle and crispy nori.",
                950000L, null, "/assets/images/dishes/otoro-tartare.jpg", true, 12);
        added += ensureDish(catSteaks, "Steamed Alaskan Red King Crab Legs (800g)",
                "Sweet wild-caught Alaskan Red King Crab legs steamed table-side and glazed with vintage Champagne saffron butter, charred Amalfi lemon, and tarragon.",
                3200000L, 2950000L, "/assets/images/dishes/king-crab.jpg", true, 25);
        added += ensureDish(catSteaks, "Herb-Crusted New Zealand Rack of Lamb",
                "Pasture-raised Te Mana New Zealand lamb rack roasted with Dijon herb crust, served medium-rare alongside roasted garlic confit and rosemary veal demi-glace.",
                880000L, null, "/assets/images/dishes/lamb-rack.jpg", false, 22);
        added += ensureDish(catHotpot, "Charcoal-Grilled Miyazaki A5 Wagyu Ribeye (300g)",
                "Prize-winning Miyazaki A5 Wagyu ribeye grilled over Kishu Binchotan white charcoal, accompanied by Maldon sea salt flakes, fresh wasabi, and crispy garlic chips.",
                3450000L, 3150000L, "/assets/images/dishes/miyazaki-ribeye.jpg", true, 18);
        added += ensureDish(catHotpot, "Braised South African Abalone Imperial Hotpot",
                "Whole South African abalone braised slowly with cordyceps, sea cucumber, dry matsutake mushrooms, and golden saffron collagen broth.",
                2450000L, 2200000L, "/assets/images/dishes/abalone-hotpot.jpg", true, 25);
        added += ensureDish(catDesserts, "24K Gold Leaf Valrhona Chocolate Mille-Feuille",
                "Crisp caramelized inverted puff pastry layered with Guanaja 70% dark Valrhona chocolate ganache, Piedmont hazelnut praline cream, and edible 24K gold leaf.",
                390000L, null, "https://images.unsplash.com/photo-1606313564200-e75d5e30476c?auto=format&fit=crop&w=900&q=80", true, 10);

        // 3 Luxury Wines & Mineral Water
        added += ensureDish(catDrinks, "Château Margaux Pavillon Rouge Bordeaux (750ml)",
                "Premier Grand Cru estate second wine from Margaux, Bordeaux featuring velvety blackcurrant, cedarwood, violet aromatics, and an opulent silky finish.",
                6800000L, 6200000L, "/assets/images/dishes/bordeaux-wine.jpg", true, 5);
        added += ensureDish(catDrinks, "Dom Pérignon Vintage Brut Champagne (750ml)",
                "Iconic prestige cuvée vintage Champagne crafted in Hautvillers, bursting with brioche, white blossom, citrus zest, and remarkably fine persistent bubbles.",
                7900000L, null, "/assets/images/dishes/vintage-champagne.jpg", true, 5);
        added += ensureDish(catDrinks, "San Pellegrino Sparkling Fine Mineral Water (750ml)",
                "Imported Italian sparkling natural mineral water from the foothills of the Alps near Bergamo, prized by sommeliers for delicate effervescence alongside Wagyu and caviar.",
                185000L, null, "/assets/images/dishes/sparkling-mineral-water.jpg", false, 3);

        // Sample Sold-Out Dish for QR Scan UI demo (grayed out & non-selectable)
        added += ensureDish(catSteaks, "Wild Hokkaido Uni & Black Truffle Capellini (Seasonal)",
                "Limited daily allocation of Hokkaido Bafun sea urchin pasta with Périgord black truffle — currently sold out for tonight's seating.",
                1450000L, null, "/assets/images/dishes/otoro-tartare.jpg", false, 16, DishStatus.OUT_OF_STOCK);

        if (added > 0) {
            log.info("[SavoraDatabaseSeeder] Added {} luxury menu dishes & fine beverages.", added);
        }
    }

    private Category ensureCategory(String name, String description, int displayOrder) {
        return categoryRepository.findFirstByCategoryNameIgnoreCase(name)
                .orElseGet(() -> categoryRepository.save(Category.builder()
                        .categoryName(name)
                        .description(description)
                        .displayOrder(displayOrder)
                        .isActive(true)
                        .build()));
    }

    private int ensureDish(
            Category category,
            String dishName,
            String description,
            long price,
            Long discountPrice,
            String thumbnailUrl,
            boolean isSignature,
            int prepMinutes
    ) {
        return ensureDish(category, dishName, description, price, discountPrice, thumbnailUrl, isSignature, prepMinutes, DishStatus.AVAILABLE);
    }

    private int ensureDish(
            Category category,
            String dishName,
            String description,
            long price,
            Long discountPrice,
            String thumbnailUrl,
            boolean isSignature,
            int prepMinutes,
            DishStatus status
    ) {
        if (dishRepository.existsByDishNameIgnoreCase(dishName)) {
            return 0;
        }
        dishRepository.save(Dish.builder()
                .category(category)
                .dishName(dishName)
                .description(description)
                .price(BigDecimal.valueOf(price))
                .discountPrice(discountPrice != null ? BigDecimal.valueOf(discountPrice) : null)
                .thumbnailUrl(thumbnailUrl)
                .isSignature(isSignature)
                .preparationTimeMinutes(prepMinutes)
                .status(status != null ? status : DishStatus.AVAILABLE)
                .build());
        return 1;
    }

    /**
     * Đảm bảo cột reviews.customer_id cho phép NULL trên MySQL cũ đã chạy schema ban đầu,
     * phục vụ khách vãng lai đánh giá món đã phục vụ ngay trên Table QR.
     */
    private void ensureReviewsTableCompatible() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("mysql")) {
                return;
            }
            String checkSql = """
                    SELECT IS_NULLABLE
                    FROM INFORMATION_SCHEMA.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'reviews'
                      AND COLUMN_NAME = 'customer_id'
                    """;
            try (PreparedStatement ps = conn.prepareStatement(checkSql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next() && "NO".equalsIgnoreCase(rs.getString(1))) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("ALTER TABLE reviews MODIFY COLUMN customer_id INT NULL");
                        log.info("[SavoraDatabaseSeeder] Updated reviews.customer_id to NULLABLE for Table QR guest reviews.");
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[SavoraDatabaseSeeder] Skipped reviews schema check: {}", ex.getMessage());
        }
    }

    /**
     * Đảm bảo mọi bàn ăn đều có qr_token ngẫu nhiên (kể cả DB nhập từ file SQL mẫu ban đầu).
     */
    private void ensureTableQrTokensPopulated() {
        List<DiningTable> tables = diningTableRepository.findAll();
        boolean changed = false;
        for (DiningTable table : tables) {
            if (table.getQrToken() == null || table.getQrToken().isBlank()) {
                table.setQrToken(java.util.UUID.randomUUID().toString().replace("-", ""));
                changed = true;
            }
        }
        if (changed) {
            diningTableRepository.saveAllAndFlush(tables);
            log.info("[SavoraDatabaseSeeder] Backfilled missing qr_token for dining tables.");
        }
    }

    private Role ensureRole(String name, String desc) {
        return roleRepository.findByRoleName(name)
                .orElseGet(() -> roleRepository.save(Role.builder().roleName(name).description(desc).build()));
    }

    private User ensureUser(String first, String last, String email, String phone, String hash, Role role) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseGet(() -> userRepository.save(User.builder()
                        .firstName(first)
                        .lastName(last)
                        .email(email)
                        .phone(phone)
                        .passwordHash(hash)
                        .gender(Gender.OTHER)
                        .status(UserStatus.ACTIVE)
                        .roles(Set.of(role))
                        .build()));
    }
}
