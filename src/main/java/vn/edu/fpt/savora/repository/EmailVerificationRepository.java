package vn.edu.fpt.savora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.EmailVerification;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Integer> {

    Optional<EmailVerification> findTopByEmailIgnoreCaseAndIsUsedFalseOrderByCreatedAtDesc(String email);

    List<EmailVerification> findByEmailIgnoreCaseAndIsUsedFalse(String email);
}
