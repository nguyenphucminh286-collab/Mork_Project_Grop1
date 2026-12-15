package vn.edu.fpt.savora.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.enums.ReservationStatus;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface ReservationRepository extends JpaRepository<Reservation, Integer> {

    List<Reservation> findByReservationDateAndStatusIn(LocalDate reservationDate, Collection<ReservationStatus> statuses);

    List<Reservation> findByStatusIn(Collection<ReservationStatus> statuses);

    @Query("SELECT r FROM Reservation r WHERE r.diningTable.tableId = :tableId AND r.reservationDate = :date AND r.status IN :statuses ORDER BY r.reservationTime ASC")
    List<Reservation> findActiveByTableAndDate(
            @Param("tableId") Integer tableId,
            @Param("date") LocalDate date,
            @Param("statuses") Collection<ReservationStatus> statuses
    );

    @Query("SELECT r FROM Reservation r WHERE r.diningTable.tableId = :tableId AND r.reservationDate >= :fromDate ORDER BY r.reservationDate ASC, r.reservationTime ASC")
    List<Reservation> findAllByTableFromDate(
            @Param("tableId") Integer tableId,
            @Param("fromDate") LocalDate fromDate
    );

    List<Reservation> findByCustomer_UserIdOrderByCreatedAtDesc(Integer userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reservation r WHERE r.reservationId = :reservationId")
    java.util.Optional<Reservation> findByIdForUpdate(@Param("reservationId") Integer reservationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reservation r WHERE UPPER(r.reservationCode) = UPPER(:reservationCode)")
    java.util.Optional<Reservation> findFirstByReservationCodeForUpdate(@Param("reservationCode") String reservationCode);
}
