package atmin.modules.payment.repository;

import atmin.modules.payment.entity.Invoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, String> {
    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);
    Optional<Invoice> findByOrderId(String orderId);
    boolean existsByOrderId(String orderId);
    Page<Invoice> findAllByOrderByIssuedDateDesc(Pageable pageable);
}
