package dev.banari.recon;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

@Service
class Reconciliation {
    enum Outcome { MATCHED, MISMATCH, LEDGER_ONLY, SETTLEMENT_ONLY }
    record Comparison(String id, Payment ledger, Payment settlement, Outcome outcome,
                      List<String> differences, boolean review) {}
    record Totals(String period, String ledger, String settlement, String difference) {}
    record Report(String threshold, List<Comparison> rows, List<Totals> daily, List<Totals> monthly) {}

    private final BigDecimal threshold;

    Reconciliation(@Value("${recon.threshold}") BigDecimal threshold) {
        if (threshold.signum() <= 0) throw new IllegalArgumentException("Threshold must be positive");
        this.threshold = threshold.setScale(2);
    }

    Report reconcile(PaymentStore.Book book) {
        var ids = new TreeSet<>(book.ledger().keySet());
        ids.addAll(book.settlement().keySet());
        var rows = ids.stream().map(id -> compare(id, book.ledger().get(id), book.settlement().get(id))).toList();
        return new Report(threshold.toPlainString(), rows, totals(book, LocalDate::toString),
                totals(book, date -> YearMonth.from(date).toString()));
    }

    private Comparison compare(String id, Payment left, Payment right) {
        List<String> differences = new ArrayList<>();
        Outcome outcome;
        if (left == null) {
            outcome = Outcome.SETTLEMENT_ONLY;
        } else if (right == null) {
            outcome = Outcome.LEDGER_ONLY;
        } else {
            if (!left.account().equals(right.account())) differences.add("account");
            if (!left.date().equals(right.date())) differences.add("date");
            if (left.amount().compareTo(right.amount()) != 0) differences.add("amount");
            if (left.status() != right.status()) differences.add("status");
            outcome = differences.isEmpty() ? Outcome.MATCHED : Outcome.MISMATCH;
        }
        return new Comparison(id, left, right, outcome, differences, flagged(left) || flagged(right));
    }

    private boolean flagged(Payment payment) {
        return payment != null && payment.amount().compareTo(threshold) >= 0;
    }

    private List<Totals> totals(PaymentStore.Book book, Function<LocalDate, String> period) {
        var left = sum(book.ledger().values(), period);
        var right = sum(book.settlement().values(), period);
        var periods = new TreeSet<>(left.keySet());
        periods.addAll(right.keySet());
        return periods.stream().map(key -> {
            BigDecimal a = left.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal b = right.getOrDefault(key, BigDecimal.ZERO);
            return new Totals(key, a.setScale(2).toPlainString(), b.setScale(2).toPlainString(),
                    a.subtract(b).setScale(2).toPlainString());
        }).toList();
    }

    private Map<String, BigDecimal> sum(Collection<Payment> payments, Function<LocalDate, String> period) {
        Map<String, BigDecimal> sums = new TreeMap<>();
        for (Payment payment : payments) {
            if (payment.status() == Payment.Status.COMPLETED) {
                sums.merge(period.apply(payment.date()), payment.amount(), BigDecimal::add);
            }
        }
        return sums;
    }
}
