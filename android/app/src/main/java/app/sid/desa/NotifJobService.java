package app.sid.desa;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

public class NotifJobService extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context c = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Notif.poll(c);
                } catch (Throwable ignored) {
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
