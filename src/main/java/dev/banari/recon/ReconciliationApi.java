package dev.banari.recon;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class ReconciliationApi {
    private final PaymentCsv csv;
    private final PaymentStore store;
    private final Reconciliation engine;

    ReconciliationApi(PaymentCsv csv, PaymentStore store, Reconciliation engine) {
        this.csv = csv;
        this.store = store;
        this.engine = engine;
    }

    @PostMapping(value = "/imports", consumes = "multipart/form-data", headers = "X-Ledger-Check=1")
    PaymentStore.ImportResult upload(@RequestPart("ledger") MultipartFile ledger,
                                    @RequestPart("settlement") MultipartFile settlement) {
        return store.save(csv.read(ledger, Payment.Source.LEDGER), csv.read(settlement, Payment.Source.SETTLEMENT));
    }

    @GetMapping("/report")
    Reconciliation.Report report() {
        return engine.reconcile(store.snapshot());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(IllegalArgumentException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }

    @ExceptionHandler(PaymentStore.Conflict.class)
    ProblemDetail conflict(PaymentStore.Conflict error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ProblemDetail concurrentImport() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Overlapping import. Retry both files.");
    }
}
