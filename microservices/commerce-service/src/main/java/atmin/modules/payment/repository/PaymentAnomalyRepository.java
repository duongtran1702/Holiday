package atmin.modules.payment.repository;

import atmin.modules.payment.entity.PaymentAnomaly;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PaymentAnomalyRepository extends JpaRepository<PaymentAnomaly, String> {
    Page<PaymentAnomaly> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<PaymentAnomaly> findByResolvedOrderByCreatedAtDesc(Boolean resolved, Pageable pageable);
}
