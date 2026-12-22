package __PACKAGE__;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsGroupedByPeriodResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.LocalTimeRangeFilter;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.BodyFatRecord;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.ExerciseSessionType;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.WeightRecord;
import android.os.Build;
import android.os.OutcomeReceiver;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Health Connect lesen (seit HealthLog 2.15), ueber die Android-eigene Schnittstelle ab Android 14
 * (keine Zusatzbibliothek). Nur lesen, nur diese Arten: Schritte, Gewicht, Koerperfett, Training,
 * Ruhepuls, Blutdruck. Ergebnis je Tag als JSON; die Web-App mischt es ein (hcMerge).
 * Was Daniel nicht freigibt, fehlt einfach (Fehler je Art in "gaps").
 */
public final class HealthData {
    private static final String TAG = "HealthData";
    static final String[] PERMS = {
        "android.permission.health.READ_STEPS", "android.permission.health.READ_WEIGHT", "android.permission.health.READ_BODY_FAT",
        "android.permission.health.READ_EXERCISE", "android.permission.health.READ_RESTING_HEART_RATE", "android.permission.health.READ_BLOOD_PRESSURE" };
    static final int REQ_PERM = 4714;
    private HealthData() {}

    static boolean available(Context c) {
        return Build.VERSION.SDK_INT >= 34 && c.getSystemService(HealthConnectManager.class) != null;
    }

    static String status(Context c) {
        try {
            JSONObject o = new JSONObject();
            o.put("available", available(c)); o.put("sdk", Build.VERSION.SDK_INT);
            JSONArray g = new JSONArray();
            if (available(c)) for (String p : PERMS) if (c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) g.put(p.substring(p.lastIndexOf('.') + 1));
            o.put("granted", g);
            return o.toString();
        } catch (Exception e) { return "{\"available\":false}"; }
    }

    static void requestPerms(Activity a) {
        if (!available(a)) return;
        a.requestPermissions(PERMS, REQ_PERM);
    }

    static void openSettings(Activity a) {
        try { a.startActivity(new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME, a.getPackageName())); }
        catch (Exception e) {
            try { a.startActivity(new Intent("android.health.connect.action.HEALTH_HOME_SETTINGS")); } catch (Exception ignored) {}
        }
    }

    private static boolean has(Context c, String p) { return c.checkSelfPermission("android.permission.health." + p) == PackageManager.PERMISSION_GRANTED; }

    private static JSONObject day(JSONObject days, String d) throws Exception {
        JSONObject o = days.optJSONObject(d);
        if (o == null) { o = new JSONObject(); days.put(d, o); }
        return o;
    }

    private static String dayOf(Instant t, ZoneId z) { return t.atZone(z).toLocalDate().toString(); }

    /** Letzte `n` Tage lesen (blockiert, also im Hintergrund aufrufen). */
    static String read(Context c, int n) {
        JSONObject out = new JSONObject();
        JSONArray gaps = new JSONArray();
        final ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            if (!available(c)) { out.put("error", "Health Connect gibt es erst ab Android 14."); return out.toString(); }
            HealthConnectManager hc = c.getSystemService(HealthConnectManager.class);
            ZoneId z = ZoneId.systemDefault();
            LocalDate end = LocalDate.now(z).plusDays(1), start = end.minusDays(Math.max(1, Math.min(n, 30)));
            Instant i0 = start.atStartOfDay(z).toInstant(), i1 = end.atStartOfDay(z).toInstant();
            TimeInstantRangeFilter range = new TimeInstantRangeFilter.Builder().setStartTime(i0).setEndTime(i1).build();
            JSONObject days = new JSONObject();

            if (has(c, "READ_STEPS")) {
                // Schritte ueber die Summe je Tag, damit Handy und Uhr nicht doppelt zaehlen
                LocalTimeRangeFilter lr = new LocalTimeRangeFilter.Builder().setStartTime(start.atStartOfDay()).setEndTime(end.atStartOfDay()).build();
                AggregateRecordsRequest<Long> req = new AggregateRecordsRequest.Builder<Long>(lr).addAggregationType(StepsRecord.STEPS_COUNT_TOTAL).build();
                final Object[] box = new Object[1]; final CountDownLatch l = new CountDownLatch(1);
                hc.aggregateGroupByPeriod(req, Period.ofDays(1), ex, new OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<Long>>, HealthConnectException>() {
                    @Override public void onResult(List<AggregateRecordsGroupedByPeriodResponse<Long>> r) { box[0] = r; l.countDown(); }
                    @Override public void onError(HealthConnectException e) { box[0] = e; l.countDown(); }
                });
                l.await(20, TimeUnit.SECONDS);
                if (box[0] instanceof List) {
                    @SuppressWarnings("unchecked") List<AggregateRecordsGroupedByPeriodResponse<Long>> r = (List<AggregateRecordsGroupedByPeriodResponse<Long>>) box[0];
                    for (AggregateRecordsGroupedByPeriodResponse<Long> g : r) { Long s = g.get(StepsRecord.STEPS_COUNT_TOTAL); if (s != null && s > 0) day(days, g.getStartTime().toLocalDate().toString()).put("schritte", s); }
                } else gaps.put("Schritte: " + msg(box[0]));
            }
            if (has(c, "READ_WEIGHT")) {
                Object r = readAll(hc, ex, WeightRecord.class, range);
                if (r instanceof List) for (Object o : (List<?>) r) { WeightRecord w = (WeightRecord) o; double kg = w.getWeight().getInGrams() / 1000.0; if (kg > 20 && kg < 400) day(days, dayOf(w.getTime(), z)).put("gewicht", Math.round(kg * 10) / 10.0); }
                else gaps.put("Gewicht: " + msg(r));
            }
            if (has(c, "READ_BODY_FAT")) {
                Object r = readAll(hc, ex, BodyFatRecord.class, range);
                if (r instanceof List) for (Object o : (List<?>) r) { BodyFatRecord b = (BodyFatRecord) o; day(days, dayOf(b.getTime(), z)).put("fett_pct", Math.round(b.getPercentage().getValue() * 10) / 10.0); }
                else gaps.put("Körperfett: " + msg(r));
            }
            if (has(c, "READ_RESTING_HEART_RATE")) {
                Object r = readAll(hc, ex, RestingHeartRateRecord.class, range);
                if (r instanceof List) for (Object o : (List<?>) r) { RestingHeartRateRecord h = (RestingHeartRateRecord) o; day(days, dayOf(h.getTime(), z)).put("ruhepuls", h.getBeatsPerMinute()); }
                else gaps.put("Ruhepuls: " + msg(r));
            }
            if (has(c, "READ_BLOOD_PRESSURE")) {
                Object r = readAll(hc, ex, BloodPressureRecord.class, range);
                if (r instanceof List) for (Object o : (List<?>) r) { BloodPressureRecord b = (BloodPressureRecord) o; JSONObject d = day(days, dayOf(b.getTime(), z));
                    d.put("rr_sys", Math.round(b.getSystolic().getInMillimetersOfMercury())); d.put("rr_dia", Math.round(b.getDiastolic().getInMillimetersOfMercury())); }
                else gaps.put("Blutdruck: " + msg(r));
            }
            if (has(c, "READ_EXERCISE")) {
                Object r = readAll(hc, ex, ExerciseSessionRecord.class, range);
                if (r instanceof List) for (Object o : (List<?>) r) {
                    ExerciseSessionRecord e = (ExerciseSessionRecord) o;
                    JSONObject w = new JSONObject();
                    w.put("typ", typ(e.getExerciseType()));
                    if (e.getTitle() != null && e.getTitle().length() > 0) w.put("titel", e.getTitle().toString());
                    w.put("start", e.getStartTime().atZone(z).toLocalTime().toString().substring(0, 5));
                    w.put("ende", e.getEndTime().atZone(z).toLocalTime().toString().substring(0, 5));
                    w.put("min", Math.round((e.getEndTime().toEpochMilli() - e.getStartTime().toEpochMilli()) / 60000.0));
                    w.put("app", e.getMetadata().getDataOrigin().getPackageName());
                    JSONObject d = day(days, dayOf(e.getStartTime(), z));
                    JSONArray a = d.optJSONArray("training"); if (a == null) { a = new JSONArray(); d.put("training", a); }
                    a.put(w);
                }
                else gaps.put("Training: " + msg(r));
            }
            out.put("days", days); out.put("gaps", gaps); out.put("at", System.currentTimeMillis());
        } catch (Exception e) {
            Log.w(TAG, "read", e);
            try { out.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) {}
        } finally { ex.shutdown(); }
        return out.toString();
    }

    private static String msg(Object o) { return o instanceof Exception ? String.valueOf(((Exception) o).getMessage()) : "keine Antwort"; }

    private static <T extends Record> Object readAll(HealthConnectManager hc, Executor ex, Class<T> cls, TimeInstantRangeFilter range) throws InterruptedException {
        ReadRecordsRequestUsingFilters<T> req = new ReadRecordsRequestUsingFilters.Builder<>(cls).setTimeRangeFilter(range).setPageSize(1000).build();
        final Object[] box = new Object[1]; final CountDownLatch l = new CountDownLatch(1);
        hc.readRecords(req, ex, new OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException>() {
            @Override public void onResult(ReadRecordsResponse<T> r) { box[0] = r.getRecords(); l.countDown(); }
            @Override public void onError(HealthConnectException e) { box[0] = e; l.countDown(); }
        });
        l.await(20, TimeUnit.SECONDS);
        return box[0];
    }

    private static String typ(int t) {
        switch (t) {
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_WEIGHTLIFTING: return "Kraft";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING: return "Intervall";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING_TREADMILL: return "Laufen";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING_STATIONARY: return "Rad";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING: return "Gehen";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_POOL:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER: return "Schwimmen";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_RACQUETBALL:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_TENNIS:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_SQUASH:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_BADMINTON: return "Schläger";
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_YOGA:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_STRETCHING:
            case ExerciseSessionType.EXERCISE_SESSION_TYPE_PILATES: return "Beweglichkeit";
            default: return "Training";
        }
    }
}
