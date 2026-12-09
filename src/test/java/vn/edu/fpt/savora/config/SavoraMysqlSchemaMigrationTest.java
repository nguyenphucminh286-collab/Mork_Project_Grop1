package vn.edu.fpt.savora.config;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SavoraMysqlSchemaMigrationTest {

    @Test
    void skipsNonMysqlDatabasesCleanly() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(ds.getConnection()).thenReturn(conn);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("H2");

        SavoraMysqlSchemaMigration migration = new SavoraMysqlSchemaMigration(ds);
        migration.run(null);

        verify(conn, never()).createStatement();
    }

    @Test
    void altersMysqlPaymentsWalletEnumAndPreOrderEnumAndDropsLegacyCheck() throws Exception {
        DataSource ds = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(ds.getConnection()).thenReturn(conn);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("MySQL");

        PreparedStatement checkPs = mock(PreparedStatement.class);
        ResultSet checkRs = mock(ResultSet.class);
        when(checkRs.next()).thenReturn(true, false);
        when(checkRs.getString(1)).thenReturn("payments");
        when(checkRs.getString(2)).thenReturn("payments_chk_1");
        when(checkPs.executeQuery()).thenReturn(checkRs);

        PreparedStatement colExistsPs = mock(PreparedStatement.class);
        ResultSet colExistsRs = mock(ResultSet.class);
        when(colExistsRs.next()).thenReturn(true);
        when(colExistsRs.getInt(1)).thenReturn(1);
        when(colExistsPs.executeQuery()).thenReturn(colExistsRs);

        PreparedStatement colTypePs = mock(PreparedStatement.class);
        ResultSet colTypeRs = mock(ResultSet.class);
        when(colTypeRs.next()).thenReturn(true);
        when(colTypeRs.getString(1)).thenReturn("int");
        when(colTypePs.executeQuery()).thenReturn(colTypeRs);

        PreparedStatement statsPs = mock(PreparedStatement.class);
        ResultSet statsRs = mock(ResultSet.class);
        when(statsRs.next()).thenReturn(true, false, false, false, false);
        when(statsRs.getString(1)).thenReturn("order_id");
        when(statsRs.getInt(2)).thenReturn(0);
        when(statsPs.executeQuery()).thenReturn(statsRs);

        when(conn.prepareStatement(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            if (sql.contains("TABLE_CONSTRAINTS")) return checkPs;
            if (sql.contains("STATISTICS")) return statsPs;
            if (sql.contains("COLUMN_TYPE")) return colTypePs;
            return colExistsPs;
        });

        List<String> executed = new ArrayList<>();
        Statement st = mock(Statement.class);
        when(conn.createStatement()).thenReturn(st);
        when(st.execute(anyString())).thenAnswer(inv -> {
            executed.add(inv.getArgument(0, String.class));
            return false;
        });

        new SavoraMysqlSchemaMigration(ds).run(null);

        assertTrue(executed.stream().anyMatch(s -> s.contains("UPDATE dining_tables SET qr_token = REPLACE(UUID(), '-', '')")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("CREATE INDEX `idx_payments_order` ON `payments` (`order_id`)")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("ALTER TABLE `payments` DROP INDEX `order_id`")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("DROP CHECK `payments_chk_1`")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("payments MODIFY COLUMN payment_method ENUM('CASH', 'BANK_TRANSFER', 'WALLET', 'VN_PAY', 'CARD')")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("payments MODIFY COLUMN order_id int NULL")));
        assertTrue(executed.stream().anyMatch(s -> s.contains("restaurant_orders MODIFY COLUMN order_type ENUM('DINE_IN', 'TAKEAWAY', 'PRE_ORDER')")));
    }
}
