package com.example.trojanrideshare.ui.ride;

import android.content.Context;
import android.content.Intent;
import android.provider.CalendarContract;

import com.example.trojanrideshare.R;
import com.example.trojanrideshare.service.RideCalendarEvent;
import com.example.trojanrideshare.util.Constants;

/** Opens an editable event in the user's calendar app; the user chooses Save. */
public final class RideCalendarIntent {
    private RideCalendarIntent() { }

    public static Intent create(Context context, RideCalendarEvent event) {
        return new Intent(Intent.ACTION_INSERT)
                .setDataAndType(CalendarContract.Events.CONTENT_URI, "vnd.android.cursor.dir/event")
                .putExtra(CalendarContract.Events.TITLE,
                        context.getString(R.string.calendar_event_title, event.title))
                .putExtra(CalendarContract.Events.EVENT_LOCATION, event.pickup)
                .putExtra(CalendarContract.Events.DESCRIPTION,
                        context.getString(R.string.calendar_event_description,
                                event.pickup, event.destination))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.beginMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
                .putExtra(CalendarContract.Events.EVENT_TIMEZONE, Constants.DISPLAY_ZONE.getId());
    }
}
