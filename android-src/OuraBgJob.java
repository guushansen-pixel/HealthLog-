package __PACKAGE__;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

import java.util.Calendar;

/**
 * Oura-Abruf als Auftrag (seit HealthLog 2.17.2), gestellt vom Wecker in OuraBg. Android startet ihn erst,
 * wenn Netz da ist, und laesst ihn bis zu 10 min laufen. Scheitert er, versucht Android es nach 10, 20,
 * 30 ... min erneut, aber nur bis 14 Uhr: Danach kommt ohnehin der naechste Morgen.
 */
public class OuraBgJob extends JobService {
    private static final int LAST_HOUR = 14;

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context c = getApplicationContext();
        new Thread(() -> {
            boolean done = false;
            try { done = OuraBg.attempt(c, "Auftrag"); }
            finally { jobFinished(params, !done && early()); }
        }, "OuraBgJob").start();
        return true;
    }

    /** Netz weg oder Zeit um: spaeter noch einmal. */
    @Override
    public boolean onStopJob(JobParameters params) { return early(); }

    private static boolean early() { return Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < LAST_HOUR; }
}
