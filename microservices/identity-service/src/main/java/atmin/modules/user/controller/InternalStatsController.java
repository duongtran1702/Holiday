package atmin.modules.user.controller;

import atmin.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class InternalStatsController {

    private final UserRepository userRepository;

    @GetMapping({"/api/v1/internal/stats/new-customers", "/internal/stats/new-customers"})
    public Map<String, Object> countNewCustomers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        LocalDateTime effectiveFrom = from != null ? from : LocalDate.now().atStartOfDay();
        LocalDateTime effectiveTo = to != null ? to : LocalDateTime.now();
        long count = userRepository.countByRoles_NameAndDeletedAtIsNullAndCreatedAtBetween(
                "CUSTOMER", effectiveFrom, effectiveTo);
        return Map.of(
                "from", effectiveFrom.toString(),
                "to", effectiveTo.toString(),
                "count", count);
    }
}
