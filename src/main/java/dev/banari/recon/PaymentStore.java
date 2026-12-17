package dev.banari.recon;

import dev.banari.recon.Payment.Source;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
class PaymentStore {
    static class Conflict extends RuntimeException {
        Conflict(Source source, String id) {
            super(source + ": " + id + " has conflicting values. Neither file was saved.");
        }
    }

    record ImportResult(int inserted, int duplicates) {}
    record Book(Map<String, Payment> ledger, Map<String, Payment> settlement) {
        Map<String, Payment> side(Source source) {
            return source == Source.LEDGER ? ledger : settlement;
        }
    }

    private final JdbcTemplate db;

    PaymentStore(JdbcTemplate db) {
        this.db = db;
    }

    Book snapshot() {
        var book = new Book(new TreeMap<>(), new TreeMap<>());
        db.query("SELECT source_name, transaction_id, account_id, booked_on, amount, payment_status FROM payment",
                (RowCallbackHandler) rs -> {
                    var payment = new Payment(rs.getString("transaction_id"), rs.getString("account_id"),
                            rs.getObject("booked_on", LocalDate.class), rs.getBigDecimal("amount"),
                            Payment.Status.valueOf(rs.getString("payment_status")));
                    book.side(Source.valueOf(rs.getString("source_name"))).put(payment.id(), payment);
                });
        return book;
    }

    @Transactional
    public ImportResult save(List<Payment> ledger, List<Payment> settlement) {
        Book book = snapshot();
        int inserted = append(Source.LEDGER, ledger, book.ledger())
                + append(Source.SETTLEMENT, settlement, book.settlement());
        return new ImportResult(inserted, ledger.size() + settlement.size() - inserted);
    }

    private int append(Source source, List<Payment> incoming, Map<String, Payment> known) {
        List<Object[]> additions = new ArrayList<>();
        for (Payment payment : incoming) {
            Payment existing = known.putIfAbsent(payment.id(), payment);
            if (existing == null) {
                additions.add(new Object[]{source.name(), payment.id(), payment.account(),
                        payment.date(), payment.amount(), payment.status().name()});
            } else if (!existing.equals(payment)) {
                throw new Conflict(source, payment.id());
            }
        }
        if (!additions.isEmpty()) {
            db.batchUpdate("""
                    INSERT INTO payment (source_name, transaction_id, account_id, booked_on, amount, payment_status)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, additions);
        }
        return additions.size();
    }
}
