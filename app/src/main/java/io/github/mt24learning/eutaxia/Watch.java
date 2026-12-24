package io.github.mt24learning.eutaxia;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.text.format.Formatter;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Once a day, while the phone is idle: lets go of held files whose day has come. And at most once a month
 * says that there is something to tidy, if there is enough of it. It never deletes anything else.
 */
public class Watch extends JobService {
    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final long WORTH_SAYING = 300_000_000L;
    private Thread work;

    static void start(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(1) != null) return;
        jobs.schedule(new JobInfo.Builder(1, new ComponentName(context, Watch.class))
                .setPeriodic(DAY)
                .setRequiresDeviceIdle(true)
                .setPersisted(true)
                .build());
    }

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("settings", MODE_PRIVATE);
    }

    @Override
    public boolean onStartJob(final JobParameters job) {
        if (!ThisPhone.mayLook(this)) return false;
        work = new Thread() {
            @Override
            public void run() {
                new Held(ThisPhone.storage()).expire(LocalDate.now());
                SharedPreferences settings = settings(Watch.this);
                long now = System.currentTimeMillis();
                if (settings.getBoolean("remind", true) && now - settings.getLong("lastWord", 0) > 30 * DAY) lookAround(settings, now);
                jobFinished(job, false);
            }
        };
        work.start();
        return true;
    }

    private void lookAround(SharedPreferences settings, long now) {
        Scan scan = new Scan(ThisPhone.storage(), new ThisPhone(this), now);
        try {
            scan.run();
        } catch (IOException noStorage) {
            return;
        }
        long safe = 0;
        for (String id : Scan.SAFE) safe += scan.groups.get(id).size;
        if (safe < WORTH_SAYING) return;
        settings.edit().putLong("lastWord", now).apply();

        Configuration language = new Configuration(getResources().getConfiguration());
        language.setLocale(new Locale(settings.getString("language", "en")));
        Context words = createConfigurationContext(language);
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel("tidy", words.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        notifications.notify(1, new Notification.Builder(this, "tidy")
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.sea))
                .setContentTitle(words.getString(R.string.tidy_title, Formatter.formatShortFileSize(words, safe)))
                .setContentText(words.getString(R.string.tidy_text))
                .setStyle(new Notification.BigTextStyle())
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    /** The phone is needed for something else; there is another day. */
    @Override
    public boolean onStopJob(JobParameters job) {
        return false;
    }
}
