package vn.edu.fpt.savora.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Payment;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.DepositStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.PaymentPurpose;
import vn.edu.fpt.savora.enums.PaymentStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.PaymentRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;
import vn.edu.fpt.savora.service.WalletService;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tác vụ nền tự động đồng bộ vòng đời đặt bàn, giữ bàn 60 phút,
 * quá hạn 15 phút (NO_SHOW), và vô hiệu hóa voucher hết hạn (P1-SCHED).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReservationScheduler {

    private static final int ARRIVAL_GRACE_MINUTES = 15;
    private static final int TABLE_HOLD_WINDOW_MINUTES = 60;
    private static final List<OrderStatus> ACTIVE_DINE_IN_STATUSES = List.of(
            OrderStatus.OPEN, OrderStatus.PREPARING, OrderStatus.SERVED
    );

    private final ReservationRepository reservationRepository;
    private final DiningTableRepository diningTableRepository;
    private final RestaurantOrderRepository restaurantOrderRepository;
    private final VoucherRepository voucherRepository;
    private final PaymentRepository paymentRepository;
    private final WalletService walletService;

    private Clock clock = Clock.systemDefaultZone();

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @Transactional
    public void runReservationLifecycleMaintenance() {
        LocalDateTime now = LocalDateTime.now(clock);

        // 0. Tự động hết hạn các mã nạp Ví VietQR quá 15 phút (EXPIRED)
        walletService.expireOverdueTopUps(now);

        // 1. Xử lý PENDING hết hạn & booking quá 15 phút giờ hẹn chưa check-in -> NO_SHOW
        List<Reservation> pendingOrConfirmed = reservationRepository.findByStatusIn(
                List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED)
        );
        for (Reservation r : pendingOrConfirmed) {
            if (r.getStatus() == ReservationStatus.PENDING
                    && r.getPendingExpiresAt() != null
                    && !now.isBefore(r.getPendingExpiresAt())) {
                r.setStatus(ReservationStatus.CANCELLED);
                r.setCancelReason("Auto-cancelled: 15-minute payment confirmation window expired");
                forfeitAndCancelPreOrder(r, now);
                reservationRepository.save(r);
                continue;
            }

            if (r.getReservationDate() != null && r.getReservationTime() != null) {
                LocalDateTime noShowDeadline = LocalDateTime.of(r.getReservationDate(), r.getReservationTime())
                        .plusMinutes(ARRIVAL_GRACE_MINUTES);
                if (!now.isBefore(noShowDeadline)) {
                    r.setStatus(ReservationStatus.NO_SHOW);
                    r.setCancelReason("Auto-marked No-Show: guest did not arrive within 15 minutes");
                    forfeitAndCancelPreOrder(r, now);
                    reservationRepository.save(r);
                }
            }
        }

        // 2. Đồng bộ trạng thái giữ bàn 60 phút trước giờ hẹn (AVAILABLE <-> RESERVED)
        LocalDate today = now.toLocalDate();
        LocalDateTime holdHorizon = now.plusMinutes(TABLE_HOLD_WINDOW_MINUTES);
        List<Reservation> todayActive = reservationRepository.findByReservationDateAndStatusIn(
                today, List.of(ReservationStatus.PENDING, ReservationStatus.CONFIRMED)
        );
        Set<Integer> tablesWithinHoldWindow = todayActive.stream()
                .filter(r -> r.getDiningTable() != null && r.getReservationDate() != null && r.getReservationTime() != null)
                .filter(r -> {
                    LocalDateTime start = LocalDateTime.of(r.getReservationDate(), r.getReservationTime());
                    int mins = r.getDurationMinutes() != null && r.getDurationMinutes() > 0
                            ? r.getDurationMinutes()
                            : Reservation.DEFAULT_DURATION_MINUTES;
                    LocalDateTime end = start.plusMinutes(mins);
                    return end.isAfter(now) && !start.isAfter(holdHorizon);
                })
                .map(r -> r.getDiningTable().getTableId())
                .collect(Collectors.toSet());

        for (DiningTable table : diningTableRepository.findAll()) {
            if (table.getStatus() == TableStatus.MAINTENANCE
                    || table.getStatus() == TableStatus.CLEANING
                    || table.getStatus() == TableStatus.OCCUPIED) {
                continue;
            }
            boolean hasActiveOrder = restaurantOrderRepository
                    .findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                            table.getTableId(), OrderType.DINE_IN, ACTIVE_DINE_IN_STATUSES
                    ).isPresent();
            if (hasActiveOrder) {
                continue;
            }

            boolean shouldHold = tablesWithinHoldWindow.contains(table.getTableId());
            if (shouldHold && table.getStatus() == TableStatus.AVAILABLE) {
                table.setStatus(TableStatus.RESERVED);
                diningTableRepository.save(table);
            } else if (!shouldHold && table.getStatus() == TableStatus.RESERVED) {
                table.setStatus(TableStatus.AVAILABLE);
                diningTableRepository.save(table);
            }
        }

        // 3. Tự động chuyển voucher quá hạn endDate sang EXPIRED
        List<Voucher> expiredVouchers = voucherRepository.findByStatusAndEndDateBefore(VoucherStatus.ACTIVE, now);
        for (Voucher v : expiredVouchers) {
            v.setStatus(VoucherStatus.EXPIRED);
            voucherRepository.save(v);
        }
    }

    private void forfeitAndCancelPreOrder(Reservation r, LocalDateTime now) {
        if (r.getDepositStatus() == DepositStatus.PAID) {
            r.setDepositStatus(DepositStatus.FORFEITED);
        } else if (r.getDepositStatus() == DepositStatus.PENDING) {
            r.setDepositStatus(DepositStatus.FAILED);
            for (Payment p : paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(r.getReservationId())) {
                if (p.getPaymentPurpose() == PaymentPurpose.DEPOSIT && p.getPaymentStatus() == PaymentStatus.UNPAID) {
                    p.setPaymentStatus(PaymentStatus.FAILED);
                    paymentRepository.save(p);
                }
            }
        }
        restaurantOrderRepository.findFirstByReservation_ReservationIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                r.getReservationId(),
                OrderType.PRE_ORDER,
                ACTIVE_DINE_IN_STATUSES
        ).ifPresent(pre -> {
            pre.setStatus(OrderStatus.CANCELLED);
            pre.setClosedAt(now);
            restaurantOrderRepository.save(pre);
        });
    }
}
