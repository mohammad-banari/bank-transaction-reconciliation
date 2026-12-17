package dev.banari.recon;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

@Component
class PaymentCsv {
    private static final List<String> HEADER =
            List.of("transaction_id", "account_id", "date", "amount", "status");

    List<Payment> read(MultipartFile file, Payment.Source source) {
        try {
            String input = StandardCharsets.UTF_8.newDecoder()
                    .decode(ByteBuffer.wrap(file.getBytes())).toString();
            if (input.startsWith("\uFEFF")) input = input.substring(1);
            try (var csv = CSVFormat.RFC4180.parse(new StringReader(input))) {
                var records = csv.iterator();
                if (!records.hasNext() || !records.next().toList().equals(HEADER)) {
                    throw new IllegalArgumentException(source + ": expected " + String.join(",", HEADER));
                }
                List<Payment> payments = new ArrayList<>();
                while (records.hasNext()) {
                    if (payments.size() == 5000) {
                        throw new IllegalArgumentException(source + ": maximum 5,000 payments per file.");
                    }
                    payments.add(parse(records.next(), source));
                }
                if (payments.isEmpty()) throw new IllegalArgumentException(source + ": no payments.");
                return payments;
            }
        } catch (IOException | UncheckedIOException e) {
            throw new IllegalArgumentException(source + ": unreadable CSV. Check UTF-8 and quoting.");
        }
    }

    private Payment parse(CSVRecord row, Payment.Source source) {
        String where = source + " record " + row.getRecordNumber() + ": ";
        if (row.size() != HEADER.size()) throw new IllegalArgumentException(where + "expected 5 fields.");
        for (int i = 0; i < 2; i++) {
            if (!row.get(i).matches("[A-Z0-9][A-Z0-9_-]{0,39}")) {
                throw new IllegalArgumentException(where + "invalid " + HEADER.get(i));
            }
        }
        LocalDate date;
        try {
            date = LocalDate.parse(row.get(2));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(where + "expected a valid date (YYYY-MM-DD).");
        }
        if (date.getYear() < 1000 || date.getYear() > 9999) {
            throw new IllegalArgumentException(where + "year must be between 1000 and 9999.");
        }
        if (!row.get(3).matches("[0-9]{1,14}([.][0-9]{1,2})?")) {
            throw new IllegalArgumentException(where + "expected EUR with at most two decimal places.");
        }
        BigDecimal amount = new BigDecimal(row.get(3)).setScale(2);
        if (amount.signum() <= 0) throw new IllegalArgumentException(where + "amount must be positive.");
        Payment.Status status;
        try {
            status = Payment.Status.valueOf(row.get(4));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(where + "expected COMPLETED, PENDING or FAILED.");
        }
        return new Payment(row.get(0), row.get(1), date, amount, status);
    }
}
