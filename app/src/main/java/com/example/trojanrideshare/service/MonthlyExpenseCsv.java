package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.CostShare;
import com.example.trojanrideshare.model.Location;
import com.example.trojanrideshare.model.MonthlySummary;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.util.Constants;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

/** UTF-8 CSV containing only the selected student's monthly expenses. */
public final class MonthlyExpenseCsv {
    private static final DateTimeFormatter DEPARTURE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm XXX");

    public String create(List<Ride> rides, String userId, YearMonth month) {
        MonthlySummaryService summaries = new MonthlySummaryService();
        List<Ride> selected = summaries.completedRidesForMonth(rides, userId, month);
        selected.sort(Comparator.comparingLong((Ride ride) ->
                ride.getDepartureTime().toDate().getTime())
                .thenComparing(ride -> ride.getId() == null ? "" : ride.getId()));
        StringBuilder csv = new StringBuilder();
        row(csv, "Scheduled departure (America/Los_Angeles)", "Ride", "Origin", "Destination",
                "Role", "Total ride cost (USD)", "My share (USD)", "Paid (USD)",
                "Outstanding (USD)", "Payment status");
        for (Ride ride : selected) {
            CostShare mine = ride.getCostShares().get(userId);
            long amount = mine.getAmountCents();
            row(csv, ride.getDepartureTime().toDate().toInstant().atZone(Constants.DISPLAY_ZONE)
                            .format(DEPARTURE),
                    safeText(ride.getTitle()), safeText(address(ride.getOrigin())),
                    safeText(address(ride.getDestination())),
                    ride.isOrganizer(userId) ? "Organizer" : "Participant",
                    dollars(ride.getActualCostCents()), dollars(amount),
                    dollars(mine.isPaid() ? amount : 0), dollars(mine.isPaid() ? 0 : amount),
                    mine.isPaid() ? "Paid" : "Unpaid");
        }
        MonthlySummary total = summaries.calculate(selected, userId, month);
        row(csv, "Totals", "", "", "", "", dollars(total.getTotalCostCents()),
                dollars(total.getMyShareCents()), dollars(total.getPaidCents()),
                dollars(total.getUnpaidCents()), "");
        return csv.toString();
    }

    public static String fileName(YearMonth month) {
        return "TrojanRideShare-expenses-" + month + ".csv";
    }

    private static String address(Location location) {
        return location == null ? "" : location.getAddress();
    }

    private static String dollars(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    // Keep user-supplied titles and addresses as text when opened in a spreadsheet.
    private static String safeText(String value) {
        if (value == null) return "";
        int first = 0;
        while (first < value.length() && Character.isWhitespace(value.charAt(first))) first++;
        if (!value.isEmpty() && ("=+-@".indexOf(first == value.length() ? ' ' : value.charAt(first)) >= 0
                || value.charAt(0) == '\t' || value.charAt(0) == '\r' || value.charAt(0) == '\n')) {
            return "'" + value;
        }
        return value;
    }

    private static void row(StringBuilder csv, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) csv.append(',');
            String value = cells[i] == null ? "" : cells[i];
            if (value.contains(",") || value.contains("\"") || value.contains("\r") || value.contains("\n")) {
                csv.append('"').append(value.replace("\"", "\"\"")).append('"');
            } else {
                csv.append(value);
            }
        }
        csv.append("\r\n");
    }
}
