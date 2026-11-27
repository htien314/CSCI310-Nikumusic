package com.example.trojanrideshare.ui.ride;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;

import com.example.trojanrideshare.R;
import com.example.trojanrideshare.model.Ride;
import com.example.trojanrideshare.service.MonthlyExpenseCsv;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Keeps the chosen account/month stable while the system file picker is open. */
public class MonthlyExpenseExportViewModel extends ViewModel {
    private static final String REQUEST = "expenseExportRequest";
    private static final String USER = "expenseExportUser";
    private static final String MONTH = "expenseExportMonth";
    private static final String SAVING = "expenseExportSaving";
    private final SavedStateHandle saved;
    private final MutableLiveData<Status> status = new MutableLiveData<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public static final class Status {
        public final boolean busy;
        public final int message;
        public final String month;
        public Status(boolean busy, int message, String month) {
            this.busy = busy; this.message = message; this.month = month;
        }
    }

    public MonthlyExpenseExportViewModel(SavedStateHandle saved) {
        this.saved = saved;
        if (Boolean.TRUE.equals(saved.get(SAVING))) {
            clear();
            status.setValue(new Status(false, R.string.monthly_export_interrupted, null));
        } else {
            status.setValue(new Status(request() != null, 0, null));
        }
    }

    public LiveData<Status> status() { return status; }
    public boolean isBusy() { return status.getValue() != null && status.getValue().busy; }
    public String request() { return saved.get(REQUEST); }
    public String user() { return saved.get(USER); }
    public YearMonth month() {
        String month = saved.get(MONTH);
        return month == null ? null : YearMonth.parse(month);
    }

    public boolean begin(String user, YearMonth month) {
        if (isBusy() || user == null || month == null) return false;
        saved.set(REQUEST, UUID.randomUUID().toString());
        saved.set(USER, user);
        saved.set(MONTH, month.toString());
        status.setValue(new Status(true, 0, null));
        return true;
    }

    public void cancel() { clear(); status.setValue(new Status(false, 0, null)); }

    public void fail(String request) {
        if (request == null || !request.equals(request())) return;
        clear();
        status.setValue(new Status(false, R.string.monthly_export_failed, null));
    }

    public void loading() {
        saved.set(SAVING, true);
        status.setValue(new Status(true, R.string.monthly_export_saving, null));
    }

    public void save(String request, List<Ride> rides, Uri uri, ContentResolver resolver,
                     Supplier<String> currentUser) {
        if (!request.equals(request())) return;
        String user = user();
        YearMonth month = month();
        writer.execute(() -> {
            int message;
            try {
                String csv = new MonthlyExpenseCsv().create(rides, user, month);
                if (!user.equals(currentUser.get())) {
                    throw new SecurityException("Account changed during export");
                }
                try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("No output stream");
                    output.write(csv.getBytes(StandardCharsets.UTF_8));
                }
                message = R.string.monthly_export_saved;
            } catch (IOException | RuntimeException error) {
                message = R.string.monthly_export_failed;
            }
            int result = message;
            main.post(() -> {
                if (!request.equals(request())) return;
                clear();
                status.setValue(new Status(false, result, month.toString()));
            });
        });
    }

    private void clear() {
        saved.remove(REQUEST); saved.remove(USER); saved.remove(MONTH); saved.remove(SAVING);
    }

    @Override protected void onCleared() { writer.shutdown(); }
}
