package vn.edu.fpt.savora.service;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.OrderItem;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.Review;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.OrderItemStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.ReviewRepository;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp luồng đánh giá món ăn 1 chạm từ Table QR sau khi món ở trạng thái SERVED
 * và đồng bộ dữ liệu điểm trung bình / tổng đánh giá sang Menu (/home & /qr/table).
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_dish_review_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class DishReviewIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private DiningTableRepository diningTableRepository;

    @Autowired
    private DishRepository dishRepository;

    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Test
    void qrGuestCanRateOnlyServedDishesAndUpdatesSyncToMenusAndHome() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        reviewRepository.deleteAll();

        Dish targetDish = dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)
                .stream()
                .filter(d -> d.getDishName().contains("Pumpkin") || d.getDishName().contains("Mocktail"))
                .findFirst()
                .orElseThrow();
        BigDecimal unitPrice = targetDish.getDiscountPrice() != null ? targetDish.getDiscountPrice() : targetDish.getPrice();

        DiningTable tableA = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-REV-01")
                .tableName("Review Test Table A")
                .area("1st Floor")
                .capacity(4)
                .status(TableStatus.OCCUPIED)
                .build());

        DiningTable tableB = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-REV-02")
                .tableName("Review Test Table B")
                .area("1st Floor")
                .capacity(4)
                .status(TableStatus.OCCUPIED)
                .build());

        RestaurantOrder orderA = restaurantOrderRepository.saveAndFlush(RestaurantOrder.builder()
                .orderCode("ORD-REV-001")
                .diningTable(tableA)
                .orderType(OrderType.DINE_IN)
                .subtotalAmount(unitPrice.multiply(BigDecimal.valueOf(2)))
                .totalAmount(unitPrice.multiply(BigDecimal.valueOf(2)))
                .status(OrderStatus.PREPARING)
                .build());

        RestaurantOrder orderB = restaurantOrderRepository.saveAndFlush(RestaurantOrder.builder()
                .orderCode("ORD-REV-002")
                .diningTable(tableB)
                .orderType(OrderType.DINE_IN)
                .subtotalAmount(unitPrice)
                .totalAmount(unitPrice)
                .status(OrderStatus.SERVED)
                .build());

        OrderItem cookingItem = orderItemRepository.saveAndFlush(OrderItem.builder()
                .order(orderA)
                .dish(targetDish)
                .quantity(1)
                .unitPrice(unitPrice)
                .itemStatus(OrderItemStatus.COOKING)
                .build());

        OrderItem servedItemA = orderItemRepository.saveAndFlush(OrderItem.builder()
                .order(orderA)
                .dish(targetDish)
                .quantity(1)
                .unitPrice(unitPrice)
                .itemStatus(OrderItemStatus.SERVED)
                .build());

        OrderItem servedItemB = orderItemRepository.saveAndFlush(OrderItem.builder()
                .order(orderB)
                .dish(targetDish)
                .quantity(1)
                .unitPrice(unitPrice)
                .itemStatus(OrderItemStatus.SERVED)
                .build());

        MvcResult qrPage = mockMvc.perform(get("/qr/table/T-REV-01").param("token", tableA.getQrToken()))
                .andExpect(status().isOk())
                .andReturn();
        Cookie xsrfCookie = qrPage.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "GET /qr/table/* must issue XSRF-TOKEN cookie for instant QR rating");

        // 0. Chống giả mạo bàn khi thiếu hoặc sai qrToken -> 403 FORBIDDEN
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-01\",\"orderItemId\":" + servedItemA.getOrderItemId() + ",\"rating\":5}"))
                .andExpect(status().isForbidden());

        // 1. Món đang COOKING chưa được phép đánh giá
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-01\",\"qrToken\":\"" + tableA.getQrToken()
                                + "\",\"orderItemId\":" + cookingItem.getOrderItemId() + ",\"rating\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("SERVED")));

        // 2. Chống IDOR: không thể dùng bàn T-REV-01 để rate orderItem của bàn T-REV-02
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-01\",\"qrToken\":\"" + tableA.getQrToken()
                                + "\",\"orderItemId\":" + servedItemB.getOrderItemId() + ",\"rating\":5}"))
                .andExpect(status().isBadRequest());

        // 3. Khách Walk-in (chưa login) chạm 4 sao cho món đã SERVED -> lưu thành công
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-01\",\"qrToken\":\"" + tableA.getQrToken()
                                + "\",\"orderItemId\":" + servedItemA.getOrderItemId() + ",\"rating\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.rating.myRating").value(4))
                .andExpect(jsonPath("$.data.rating.averageRating").value(4.0))
                .andExpect(jsonPath("$.data.rating.reviewCount").value(1));

        // 4. Khách chạm đổi lại thành 5 sao trên cùng orderItem -> cập nhật đúng dòng cũ, không tạo dòng trùng
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-01\",\"qrToken\":\"" + tableA.getQrToken()
                                + "\",\"orderItemId\":" + servedItemA.getOrderItemId() + ",\"rating\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating.myRating").value(5))
                .andExpect(jsonPath("$.data.rating.averageRating").value(5.0))
                .andExpect(jsonPath("$.data.rating.reviewCount").value(1));

        // Bàn T-REV-02 cũng rate 3 sao -> trung bình của món phải là (5 + 3) / 2 = 4.0 (2 reviews)
        mockMvc.perform(post("/api/public/qr/rate")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tableCode\":\"T-REV-02\",\"qrToken\":\"" + tableB.getQrToken()
                                + "\",\"orderItemId\":" + servedItemB.getOrderItemId() + ",\"rating\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating.averageRating").value(4.0))
                .andExpect(jsonPath("$.data.rating.reviewCount").value(2));

        List<Review> dishReviews = reviewRepository.findRecentByDishId(targetDish.getDishId());
        assertEquals(2, dishReviews.size());

        // 5. Kiểm tra phiên bàn QR trả về myRating tương ứng
        mockMvc.perform(get("/api/public/qr/session")
                        .param("table", "T-REV-01")
                        .param("token", tableA.getQrToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.placedItems[?(@.orderItemId==" + servedItemA.getOrderItemId() + ")].myRating").value(5));

        // 6. Kiểm tra đồng bộ sang Menu API (/home & /qr/table dùng chung), chi tiết món, tổng hợp & SSR /home
        mockMvc.perform(get("/api/public/pasgo/menu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.dishId==" + targetDish.getDishId() + ")].averageRating").value(4.0))
                .andExpect(jsonPath("$.data[?(@.dishId==" + targetDish.getDishId() + ")].reviewCount").value(2));

        mockMvc.perform(get("/api/public/pasgo/dishes/" + targetDish.getDishId() + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.averageRating").value(4.0))
                .andExpect(jsonPath("$.data.reviewCount").value(2))
                .andExpect(jsonPath("$.data.distribution['5']").value(1))
                .andExpect(jsonPath("$.data.distribution['3']").value(1));

        mockMvc.perform(get("/api/public/pasgo/menu/rating-summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.averageRating").value(4.0))
                .andExpect(jsonPath("$.data.reviewCount").value(2));

        mockMvc.perform(get("/home"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("4.0 / 5.0 (2 Verified Reviews)")));
    }
}
