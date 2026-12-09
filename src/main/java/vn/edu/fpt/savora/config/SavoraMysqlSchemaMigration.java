package vn.edu.fpt.savora.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Synchronizes existing MySQL schemas created before the P1-D Wallet &amp; 15m QR upgrade.
 * Hibernate's {@code ddl-auto: update} adds missing tables/columns but does NOT alter
 * existing MySQL ENUM definitions or relax NOT NULL on payments.order_id.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class SavoraMysqlSchemaMigration implements ApplicationRunner {

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("mysql")) {
                return;
            }
            migrateMysqlConnection(conn);
        } catch (Exception ex) {
            log.warn("[SavoraMysqlSchemaMigration] Could not inspect/migrate MySQL schema: {}", ex.getMessage());
        }
    }

    void migrateMysqlConnection(Connection conn) throws SQLException {
        // 1. Drop outdated Hibernate-generated CHECK constraints on enum-backed columns (preserve domain chk_* constraints)
        List<String[]> checkConstraints = new ArrayList<>();
        String checkSql = """
                SELECT tc.TABLE_NAME, tc.CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                WHERE tc.CONSTRAINT_SCHEMA = DATABASE()
                  AND tc.CONSTRAINT_TYPE = 'CHECK'
                  AND tc.TABLE_NAME IN ('payments', 'reservations', 'restaurant_orders', 'wallet_transactions')
                  AND tc.CONSTRAINT_NAME NOT LIKE 'chk_%'
                """;
        try (PreparedStatement ps = conn.prepareStatement(checkSql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                checkConstraints.add(new String[]{rs.getString(1), rs.getString(2)});
            }
        } catch (SQLException ex) {
            log.debug("[SavoraMysqlSchemaMigration] Check-constraint lookup skipped: {}", ex.getMessage());
        }

        for (String[] pair : checkConstraints) {
            execIgnore(conn, "ALTER TABLE `" + pair[0] + "` DROP CHECK `" + pair[1] + "`");
        }

        // 2. Backfill NULLs before tightening NOT NULL defaults
        if (columnExists(conn, "users", "wallet_balance")) {
            execIgnore(conn, "UPDATE users SET wallet_balance = 0.00 WHERE wallet_balance IS NULL");
            execIgnore(conn, "ALTER TABLE users MODIFY COLUMN wallet_balance DECIMAL(12, 2) NOT NULL DEFAULT 0.00");
        }
        if (columnExists(conn, "dining_tables", "qr_token")) {
            execIgnore(conn, "UPDATE dining_tables SET qr_token = REPLACE(UUID(), '-', '') WHERE qr_token IS NULL OR TRIM(qr_token) = ''");
        }
        if (columnExists(conn, "reservations", "customer_notified")) {
            execIgnore(conn, "UPDATE reservations SET customer_notified = 0 WHERE customer_notified IS NULL");
            execIgnore(conn, "ALTER TABLE reservations MODIFY COLUMN customer_notified TINYINT(1) NOT NULL DEFAULT 0");
        }
        if (columnExists(conn, "restaurant_orders", "voucher_detached")) {
            execIgnore(conn, "UPDATE restaurant_orders SET voucher_detached = 0 WHERE voucher_detached IS NULL");
            execIgnore(conn, "ALTER TABLE restaurant_orders MODIFY COLUMN voucher_detached TINYINT(1) NOT NULL DEFAULT 0");
        }

        // 3. Drop legacy UNIQUE indexes on non-unique foreign keys (e.g., old @OneToOne payments.order_id blocking DEPOSIT+SETTLEMENT)
        dropLegacyUniqueIndexOnColumn(conn, "payments", "order_id", "idx_payments_order");
        dropLegacyUniqueIndexOnColumn(conn, "payments", "reservation_id", "idx_payments_reservation");
        dropLegacyUniqueIndexOnColumn(conn, "restaurant_orders", "reservation_id", "idx_orders_reservation");
        dropLegacyUniqueIndexOnColumn(conn, "wallet_transactions", "reservation_id", "idx_wallet_tx_res");

        // 4. Synchronize payments ENUMs (including WALLET, DEPOSIT, REFUND) and nullable order_id
        if (columnExists(conn, "payments", "order_id")) {
            String orderIdType = getColumnType(conn, "payments", "order_id");
            if (orderIdType != null && !orderIdType.isBlank()) {
                execIgnore(conn, "ALTER TABLE payments MODIFY COLUMN order_id " + orderIdType + " NULL");
            }
        }
        modifyColumnIfPresent(conn, "payments", "payment_purpose",
                "ALTER TABLE payments MODIFY COLUMN payment_purpose ENUM('DEPOSIT', 'SETTLEMENT', 'REFUND') NOT NULL DEFAULT 'SETTLEMENT'");
        modifyColumnIfPresent(conn, "payments", "payment_method",
                "ALTER TABLE payments MODIFY COLUMN payment_method ENUM('CASH', 'BANK_TRANSFER', 'WALLET', 'VN_PAY', 'CARD') NOT NULL DEFAULT 'CASH'");
        modifyColumnIfPresent(conn, "payments", "payment_status",
                "ALTER TABLE payments MODIFY COLUMN payment_status ENUM('UNPAID', 'PAID', 'FAILED', 'REFUNDED') NOT NULL DEFAULT 'UNPAID'");

        // 4. Synchronize reservations & restaurant_orders & wallet_transactions ENUMs
        modifyColumnIfPresent(conn, "reservations", "deposit_status",
                "ALTER TABLE reservations MODIFY COLUMN deposit_status ENUM('NOT_REQUIRED', 'PENDING', 'PAID', 'APPLIED', 'REFUNDED', 'FORFEITED', 'FAILED') NOT NULL DEFAULT 'NOT_REQUIRED'");
        modifyColumnIfPresent(conn, "reservations", "status",
                "ALTER TABLE reservations MODIFY COLUMN status ENUM('PENDING', 'CONFIRMED', 'SEATED', 'COMPLETED', 'CANCELLED', 'NO_SHOW') NOT NULL DEFAULT 'PENDING'");

        modifyColumnIfPresent(conn, "restaurant_orders", "order_type",
                "ALTER TABLE restaurant_orders MODIFY COLUMN order_type ENUM('DINE_IN', 'TAKEAWAY', 'PRE_ORDER') NOT NULL DEFAULT 'DINE_IN'");
        modifyColumnIfPresent(conn, "restaurant_orders", "status",
                "ALTER TABLE restaurant_orders MODIFY COLUMN status ENUM('OPEN', 'PREPARING', 'SERVED', 'PAID', 'CLOSED', 'CANCELLED') NOT NULL DEFAULT 'OPEN'");

        modifyColumnIfPresent(conn, "wallet_transactions", "tx_type",
                "ALTER TABLE wallet_transactions MODIFY COLUMN tx_type ENUM('TOPUP', 'DEPOSIT_HOLD', 'DEPOSIT_REFUND') NOT NULL");
        modifyColumnIfPresent(conn, "wallet_transactions", "payment_method",
                "ALTER TABLE wallet_transactions MODIFY COLUMN payment_method ENUM('CASH', 'BANK_TRANSFER', 'WALLET', 'VN_PAY', 'CARD') NOT NULL DEFAULT 'BANK_TRANSFER'");
        modifyColumnIfPresent(conn, "wallet_transactions", "status",
                "ALTER TABLE wallet_transactions MODIFY COLUMN status ENUM('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED') NOT NULL DEFAULT 'PENDING'");

        log.info("[SavoraMysqlSchemaMigration] MySQL Wallet & P1-D schema check completed.");
    }

    private void dropLegacyUniqueIndexOnColumn(Connection conn, String table, String column, String fallbackNonUniqueIndexName) throws SQLException {
        if (!columnExists(conn, table, column)) {
            return;
        }
        List<String> uniqueIndexNames = new ArrayList<>();
        boolean hasNonUniqueLeadingIndex = false;
        String idxSql = """
                SELECT s.INDEX_NAME, s.NON_UNIQUE
                FROM INFORMATION_SCHEMA.STATISTICS s
                WHERE s.TABLE_SCHEMA = DATABASE()
                  AND s.TABLE_NAME = ?
                  AND s.COLUMN_NAME = ?
                  AND s.SEQ_IN_INDEX = 1
                  AND s.INDEX_NAME <> 'PRIMARY'
                """;
        try (PreparedStatement ps = conn.prepareStatement(idxSql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String idxName = rs.getString(1);
                    int nonUnique = rs.getInt(2);
                    if (nonUnique == 0) {
                        uniqueIndexNames.add(idxName);
                    } else {
                        hasNonUniqueLeadingIndex = true;
                    }
                }
            }
        } catch (SQLException ex) {
            log.debug("[SavoraMysqlSchemaMigration] Index inspection skipped for {}.{}: {}", table, column, ex.getMessage());
            return;
        }

        if (uniqueIndexNames.isEmpty()) {
            return;
        }
        if (!hasNonUniqueLeadingIndex) {
            execIgnore(conn, "CREATE INDEX `" + fallbackNonUniqueIndexName + "` ON `" + table + "` (`" + column + "`)");
        }
        for (String idxName : uniqueIndexNames) {
            execIgnore(conn, "ALTER TABLE `" + table + "` DROP INDEX `" + idxName + "`");
            log.info("[SavoraMysqlSchemaMigration] Dropped legacy UNIQUE index `{}` on {}.{}", idxName, table, column);
        }
    }

    private void modifyColumnIfPresent(Connection conn, String table, String column, String alterSql) throws SQLException {
        if (columnExists(conn, table, column)) {
            execIgnore(conn, alterSql);
        }
    }

    private boolean columnExists(Connection conn, String table, String column) throws SQLException {
        String sql = """
                SELECT COUNT(*)
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = ?
                  AND COLUMN_NAME = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private String getColumnType(Connection conn, String table, String column) throws SQLException {
        String sql = """
                SELECT COLUMN_TYPE
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = ?
                  AND COLUMN_NAME = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private void execIgnore(Connection conn, String sql) {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        } catch (SQLException ex) {
            log.warn("[SavoraMysqlSchemaMigration] Statement skipped [{}]: {}", sql, ex.getMessage());
        }
    }
}
