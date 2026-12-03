package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.OrderItem;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.OrderItemStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kiểm thử đồng thời thật trên JPA/H2 cho VĐ-BIZ-01:
 * 10 request submitQrOrder bắn song song vào cùng 1 bàn trống chỉ được phép tạo đúng 1 đơn OPEN.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_qr_conc_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=15000",
        "spring.datasource.hikari.maximum-pool-size=16",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class QrOrderConcurrencyIntegrationTest {

    @Autowired
    private QrOrderService qrOrderService;

    @Autowired
    private DiningTableRepository diningTableRepository;

    @Autowired
    private DishRepository dishRepository;

    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Test
    void concurrentSubmitQrOrderOnEmptyTableCreatesOnlyOneOpenOrderWithAllItems() throws Exception {
        DiningTable table = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-CONC-01")
                .tableName("Concurrency Test Table")
                .area("1st Floor")
                .capacity(6)
                .status(TableStatus.AVAILABLE)
                .build());

        Dish dish = dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                .findFirst()
                .orElseThrow();
        BigDecimal expectedUnitPrice = dish.getDiscountPrice() != null ? dish.getDiscountPrice() : dish.getPrice();

        int threadCount = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Future<QrTableSessionResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int round = i + 1;
            futures.add(pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try {
                    QrOrderSubmitRequest.QrCartItemRequest item = new QrOrderSubmitRequest.QrCartItemRequest();
                    item.setDishId(dish.getDishId());
                    item.setQuantity(1);
                    item.setNote("Round #" + round);

                    QrOrderSubmitRequest req = new QrOrderSubmitRequest();
                    req.setTableCode("T-CONC-01");
                    req.setQrToken(table.getQrToken());
                    req.setItems(List.of(item));
                    return qrOrderService.submitQrOrder(req, null, false);
                } catch (Throwable t) {
                    errors.add(t);
                    return null;
                }
            }));
        }

        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        for (Future<QrTableSessionResponse> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertTrue(errors.isEmpty(), () -> "Expected zero errors under concurrent QR ordering, got: " + errors);

        List<RestaurantOrder> activeOrders = restaurantOrderRepository
                .findAllByDiningTable_TableIdAndOrderTypeAndStatusIn(
                        table.getTableId(),
                        OrderType.DINE_IN,
                        List.of(OrderStatus.OPEN, OrderStatus.PREPARING, OrderStatus.SERVED)
                );
        assertEquals(1, activeOrders.size(), "Database must contain exactly 1 OPEN dine-in order for table T-CONC-01");

        RestaurantOrder singleOrder = activeOrders.get(0);
        List<OrderItem> savedItems = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(singleOrder.getOrderId());
        assertEquals(threadCount, savedItems.size(), "All 10 concurrent item submissions must belong to the same single order");

        BigDecimal expectedTotal = expectedUnitPrice.multiply(BigDecimal.valueOf(threadCount));
        assertEquals(0, expectedTotal.compareTo(singleOrder.getSubtotalAmount()));
        assertEquals(0, expectedTotal.compareTo(singleOrder.getTotalAmount()));
    }

    @Test
    void concurrentChefAndWaiterStatusUpdatesOnSameOrderDoNotDeadlock() throws Exception {
        DiningTable table = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-CONC-KDS")
                .tableName("Concurrency Kitchen Table")
                .area("1st Floor")
                .capacity(8)
                .status(TableStatus.AVAILABLE)
                .build());

        Dish dish = dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                .findFirst()
                .orElseThrow();

        int itemCount = 8;
        List<QrOrderSubmitRequest.QrCartItemRequest> cart = new ArrayList<>();
        for (int i = 0; i < itemCount; i++) {
            QrOrderSubmitRequest.QrCartItemRequest ci = new QrOrderSubmitRequest.QrCartItemRequest();
            ci.setDishId(dish.getDishId());
            ci.setQuantity(1);
            ci.setNote("Dish #" + (i + 1));
            cart.add(ci);
        }
        QrOrderSubmitRequest req = new QrOrderSubmitRequest();
        req.setTableCode("T-CONC-KDS");
        req.setQrToken(table.getQrToken());
        req.setItems(cart);

        QrTableSessionResponse created = qrOrderService.submitQrOrder(req, null, false);
        assertEquals("OPEN", created.getOrderStatus());
        List<Integer> itemIds = created.getPlacedItems().stream()
                .map(QrTableSessionResponse.QrOrderedItemDto::getOrderItemId)
                .toList();
        assertEquals(itemCount, itemIds.size());

        // 8 luồng song song cập nhật PENDING -> COOKING (tái hiện nút Start All gây deadlock cũ trên restaurant_orders)
        runConcurrentlyOnItems(itemIds, id -> qrOrderService.updateKitchenItemStatusByChef(id, "COOKING"));
        RestaurantOrder afterCookingOrder = restaurantOrderRepository.findById(created.getOrderId()).orElseThrow();
        assertEquals(OrderStatus.PREPARING, afterCookingOrder.getStatus());
        List<OrderItem> cookingItems = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(created.getOrderId());
        assertTrue(cookingItems.stream().allMatch(i -> i.getItemStatus() == OrderItemStatus.COOKING));

        // 8 luồng song song cập nhật COOKING -> READY
        runConcurrentlyOnItems(itemIds, id -> qrOrderService.updateKitchenItemStatusByChef(id, "READY"));
        List<OrderItem> readyItems = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(created.getOrderId());
        assertTrue(readyItems.stream().allMatch(i -> i.getItemStatus() == OrderItemStatus.READY));

        // 8 luồng song song phục vụ READY -> SERVED (tái hiện nút Serve All Ready của Waiter)
        runConcurrentlyOnItems(itemIds, id -> qrOrderService.markOrderItemServed(id));
        RestaurantOrder finalOrder = restaurantOrderRepository.findById(created.getOrderId()).orElseThrow();
        assertEquals(OrderStatus.SERVED, finalOrder.getStatus());
        List<OrderItem> servedItems = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(created.getOrderId());
        assertTrue(servedItems.stream().allMatch(i -> i.getItemStatus() == OrderItemStatus.SERVED));
    }

    private void runConcurrentlyOnItems(List<Integer> itemIds, java.util.function.Consumer<Integer> action) throws Exception {
        int n = itemIds.size();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Future<?>> futures = new ArrayList<>();
        for (Integer id : itemIds) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try {
                    action.accept(id);
                } catch (Throwable t) {
                    errors.add(t);
                }
                return null;
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        for (Future<?> f : futures) {
            f.get(20, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertTrue(errors.isEmpty(), () -> "Expected zero errors/deadlocks under concurrent status updates, got: " + errors);
    }
}
