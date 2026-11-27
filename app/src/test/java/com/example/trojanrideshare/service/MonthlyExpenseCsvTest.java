package com.example.trojanrideshare.service;

import com.example.trojanrideshare.model.*;
import com.example.trojanrideshare.util.Constants;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.*;
import static org.junit.Assert.*;

public class MonthlyExpenseCsvTest {
    private final MonthlyExpenseCsv csv = new MonthlyExpenseCsv();
    private final YearMonth month = YearMonth.of(2026, 11);

    @Test public void exportsOnlySelectedMonthAndUserWithSummaryMatchingTotals() {
        Ride paid = ride("paid", "2026-11-05T12:00:00-08:00", 4000, 1000, true);
        paid.setOrganizerId("alice");
        Ride unpaid = ride("unpaid", "2026-11-15T12:00:00-08:00", 1200, 500, false);
        Ride october = ride("previous month", "2026-10-31T23:59:00-07:00", 800, 400, false);
        Ride stranger = ride("someone else's ride", "2026-11-08T12:00:00-08:00", 300, 300, false);
        stranger.setCostShares(Collections.singletonMap("bob", new CostShare("bob", 300)));
        Ride cancelled = ride("cancelled", "2026-11-09T12:00:00-08:00", 600, 300, false);
        cancelled.setActivityStatus(ActivityStatus.CANCELLED);
        List<Ride> input = Arrays.asList(unpaid, october, null, stranger, cancelled, paid);
        String result = csv.create(input, "alice", month);
        assertTrue(result.contains("2026-11-05 12:00 -08:00,paid,USC,LAX,Organizer,40.00,10.00,10.00,0.00,Paid\r\n"));
        assertTrue(result.contains("unpaid,USC,LAX,Participant,12.00,5.00,0.00,5.00,Unpaid\r\n"));
        assertFalse(result.contains("previous month"));
        assertFalse(result.contains("someone else's ride"));
        assertFalse(result.contains("cancelled"));
        assertEquals(4, result.split("\r\n").length);
        assertTrue(result.endsWith("Totals,,,,,52.00,15.00,10.00,5.00,\r\n"));
        MonthlySummary summary = new MonthlySummaryService().calculate(input, "alice", month);
        assertEquals(1500, summary.getMyShareCents());
        assertEquals(1000, summary.getPaidCents());
        assertEquals(500, summary.getUnpaidCents());
    }

    @Test public void usesLosAngelesScheduledMonthEvenIfDelayedOrCompletedLater() {
        Ride utcNovemberButLocalOctober = ride("October locally", "2026-11-01T00:00:00Z", 100, 100, false);
        Ride lastInNovember = ride("November locally", "2026-12-01T07:59:00Z", 100, 100, false);
        lastInNovember.setDelayedDepartureTime(timestamp("2026-12-01T10:00:00Z"));
        lastInNovember.setCompletedAt(timestamp("2026-12-01T11:00:00Z"));
        String result = csv.create(Arrays.asList(utcNovemberButLocalOctober, lastInNovember), "alice", month);
        assertFalse(result.contains("October locally"));
        assertTrue(result.contains("2026-11-30 23:59 -08:00,November locally"));
    }

    @Test public void quotesCommasDoubleQuotesAndMultilineUnicodeText() {
        Ride ride = ride("Airport, \"late\"\nCafé", "2026-11-01T12:00:00-08:00", 101, 1, false);
        ride.setOrigin(new Location("USC, Los Angeles", 34, -118));
        String result = csv.create(Collections.singletonList(ride), "alice", month);
        assertTrue(result.contains("\"Airport, \"\"late\"\"\nCafé\",\"USC, Los Angeles\",LAX"));
        assertTrue(result.contains(",1.01,0.01,0.00,0.01,Unpaid"));
    }

    @Test public void untrustedTextCannotBecomeSpreadsheetFormulas() {
        for (String title : new String[]{"=SUM(1)", "+1+2", "-1+2", "@SUM(1)", "  =1", "\t=1", "\r=1", "\n=1"}) {
            Ride ride = ride(title, "2026-11-01T12:00:00-08:00", 100, 100, false);
            String result = csv.create(Collections.singletonList(ride), "alice", month);
            assertTrue("Not protected: " + title, result.contains("'" + title));
        }
        Ride addresses = ride("safe", "2026-11-01T12:00:00-08:00", 100, 100, false);
        addresses.setOrigin(new Location("=1+1", 34, -118));
        assertTrue(csv.create(Collections.singletonList(addresses), "alice", month).contains(",'=1+1,LAX,"));
    }

    @Test public void formatsLargeIntegerCentValuesWithoutDoubleRounding() {
        long cents = 9007199254740993L;
        Ride ride = ride("large", "2026-11-01T12:00:00-08:00", cents, cents, true);
        String result = csv.create(Collections.singletonList(ride), "alice", month);
        assertTrue(result.contains(",90071992547409.93,90071992547409.93,90071992547409.93,0.00,Paid"));
    }

    @Test public void emptyMonthContainsHeadersAndZeroTotals() {
        String result = csv.create(Collections.emptyList(), "alice", month);
        assertEquals(2, result.split("\r\n").length);
        assertTrue(result.startsWith("Scheduled departure (America/Los_Angeles),Ride,Origin,Destination,Role,"));
        assertTrue(result.endsWith("Totals,,,,,0.00,0.00,0.00,0.00,\r\n"));
    }

    @Test public void missingOptionalTextAndZeroSharesRemainValid() {
        Ride ride = ride(null, "2026-11-01T12:00:00-08:00", 100, 0, false);
        ride.setOrigin(null); ride.setDestination(null);
        String result = csv.create(Collections.singletonList(ride), "alice", month);
        assertTrue(result.contains("2026-11-01 12:00 -08:00,,,,Participant,1.00,0.00,0.00,0.00,Unpaid"));
    }

    @Test public void incompleteCostRecordsAreExcluded() {
        Ride noTotal = ride("missing total", "2026-11-01T12:00:00-08:00", 100, 100, false);
        noTotal.setActualCostCents(null);
        Ride noShare = ride("missing shares", "2026-11-01T12:00:00-08:00", 100, 100, false);
        noShare.setCostShares(null);
        Ride noTime = ride("missing time", "2026-11-01T12:00:00-08:00", 100, 100, false);
        noTime.setDepartureTime(null);
        assertEquals(csv.create(Collections.emptyList(), "alice", month),
                csv.create(Arrays.asList(noTotal, noShare, noTime), "alice", month));
    }

    @Test public void sortsChronologicallyWithoutMutatingTheInput() {
        Ride later = ride("later", "2026-11-15T12:00:00-08:00", 100, 100, false);
        Ride earlier = ride("earlier", "2026-11-01T12:00:00-08:00", 100, 100, false);
        List<Ride> input = Arrays.asList(later, earlier);
        String result = csv.create(input, "alice", month);
        assertTrue(result.indexOf(",earlier,") < result.indexOf(",later,"));
        assertSame(later, input.get(0));
    }

    @Test public void rejectsMissingRequiredInputs() {
        assertThrows(IllegalArgumentException.class, () -> csv.create(null, "alice", month));
        assertThrows(IllegalArgumentException.class, () -> csv.create(Collections.emptyList(), " ", month));
        assertThrows(IllegalArgumentException.class, () -> csv.create(Collections.emptyList(), null, month));
        assertThrows(IllegalArgumentException.class, () -> csv.create(Collections.emptyList(), "alice", null));
    }

    @Test public void defaultFileNameIdentifiesTheSelectedMonth() {
        assertEquals("TrojanRideShare-expenses-2026-11.csv", MonthlyExpenseCsv.fileName(month));
    }

    private static Timestamp timestamp(String value) {
        return new Timestamp(Date.from(java.time.OffsetDateTime.parse(value).toInstant()));
    }
    private static Ride ride(String title, String departure, long total, long share, boolean paid) {
        Ride ride = new Ride(); ride.setId(UUID.randomUUID().toString()); ride.setTitle(title);
        ride.setActivityStatus(ActivityStatus.COMPLETED); ride.setOrganizerId("bob");
        ride.setDepartureTime(timestamp(departure)); ride.setActualCostCents(total);
        ride.setOrigin(new Location("USC", 34.0224, -118.2851));
        ride.setDestination(new Location("LAX", 33.9416, -118.4085));
        CostShare mine = new CostShare("alice", share); mine.setPaid(paid);
        ride.setCostShares(Collections.singletonMap("alice", mine));
        return ride;
    }
}
