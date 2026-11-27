package com.example.trojanrideshare;

import androidx.lifecycle.SavedStateHandle;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.trojanrideshare.ui.ride.MonthlyExpenseExportViewModel;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.time.YearMonth;
import java.util.Collections;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class MonthlyExpenseExportStateTest {
    @Test public void filePickerRequestRestoresMonthAndUserAndCanBeCancelled() {
        onMain(() -> {
            SavedStateHandle saved = new SavedStateHandle();
            MonthlyExpenseExportViewModel first = new MonthlyExpenseExportViewModel(saved);
            assertTrue(first.begin("alice", YearMonth.of(2026, 11)));
            assertFalse(first.begin("bob", YearMonth.of(2026, 12)));
            MonthlyExpenseExportViewModel restored = new MonthlyExpenseExportViewModel(saved);
            assertEquals("alice", restored.user());
            assertEquals(YearMonth.of(2026, 11), restored.month());
            assertTrue(restored.isBusy());
            restored.cancel();
            assertFalse(restored.isBusy());
            assertNull(restored.request());
        });
    }

    @Test public void processRestartDuringWriteAllowsANewExport() {
        onMain(() -> {
            SavedStateHandle saved = new SavedStateHandle();
            MonthlyExpenseExportViewModel first = new MonthlyExpenseExportViewModel(saved);
            first.begin("alice", YearMonth.of(2026, 11)); first.loading();
            MonthlyExpenseExportViewModel restored = new MonthlyExpenseExportViewModel(saved);
            assertFalse(restored.isBusy());
            assertNull(restored.request());
            assertEquals(R.string.monthly_export_interrupted, restored.status().getValue().message);
            assertTrue(restored.begin("alice", YearMonth.of(2026, 12)));
            restored.cancel();
        });
    }

    @Test public void accountChangePreventsWritingAndReturnsToRetryState() throws Exception {
        File file = File.createTempFile("export-privacy-", ".csv",
                InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        Files.write(file.toPath(), "unchanged".getBytes(StandardCharsets.UTF_8));
        MonthlyExpenseExportViewModel[] operation = new MonthlyExpenseExportViewModel[1];
        onMain(() -> {
            operation[0] = new MonthlyExpenseExportViewModel(new SavedStateHandle());
            operation[0].begin("alice", YearMonth.of(2026, 11)); operation[0].loading();
            operation[0].save(operation[0].request(), Collections.emptyList(), android.net.Uri.fromFile(file),
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getContentResolver(), () -> "bob");
        });
        long until = System.currentTimeMillis() + 10000;
        boolean[] busy = {true};
        do { onMain(() -> busy[0] = operation[0].isBusy()); if (busy[0]) Thread.sleep(25); }
        while (busy[0] && System.currentTimeMillis() < until);
        assertFalse(busy[0]);
        assertEquals("unchanged", new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        file.delete();
        onMain(() -> assertEquals(R.string.monthly_export_failed, operation[0].status().getValue().message));
    }

    private void onMain(Runnable work) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(work);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }
}
