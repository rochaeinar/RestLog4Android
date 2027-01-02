package androidx.core.app;

import android.app.job.JobParameters;
import android.app.job.JobServiceEngine;
import android.app.job.JobWorkItem;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.RequiresApi;

import com.erc.log.helpers.JobParamsHolder;

/**
 * issue: https://github.com/evernote/android-job/issues/255
 *
 * copy from: https://github.com/evernote/android-job
 *
 * Implementation of a JobServiceEngine for interaction with JobIntentService.
 */
@RequiresApi(26)
public class SafeJobServiceEngineImpl extends JobServiceEngine
        implements JobIntentService.CompatJobEngine {
    static final String TAG = "JobServiceEngineImpl";

    static final boolean DEBUG = false;

    final JobIntentService mService;
    // The binder calls on the parameters run outside this holder's lock (JobParamsHolder).
    final JobParamsHolder<JobParameters> mParams = new JobParamsHolder<>();

    final class WrapperWorkItem implements JobIntentService.GenericWorkItem {
        final JobWorkItem mJobWork;

        WrapperWorkItem(JobWorkItem jobWork) {
            mJobWork = jobWork;
        }

        @Override
        public Intent getIntent() {
            return mJobWork.getIntent();
        }

        @Override
        public void complete() {
            mParams.withParams(params -> {
                try {
                    params.completeWork(mJobWork);
                } catch (SecurityException | IllegalArgumentException | IllegalStateException exception) {
                    // ignore lang.IllegalArgumentException: Given work is not active: JobWorkItem
                    // ignore SecurityException: Caller no longer running
                    exception.printStackTrace();
                }
                return null;
            });
        }
    }

    SafeJobServiceEngineImpl(JobIntentService service) {
        super(service);
        mService = service;
    }

    @Override
    public IBinder compatGetBinder() {
        return getBinder();
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (DEBUG) Log.d(TAG, "onStartJob: " + params);
        mParams.set(params);
        // We can now start dequeuing work!
        mService.ensureProcessorRunningLocked(false);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (DEBUG) Log.d(TAG, "onStartJob: " + params);
        boolean result = mService.doStopCurrentWork();
        // Once we return, the job is stopped, so its JobParameters are no
        // longer valid and we should not be doing anything with them.
        mParams.clear();
        return result;
    }

    /**
     * Dequeue some work.
     */
    @Override
    public JobIntentService.GenericWorkItem dequeueWork() {
        JobWorkItem work = mParams.withParams(params -> {
            try {
                return params.dequeueWork();
            } catch (SecurityException | IllegalStateException se) {
                //ignore
                se.printStackTrace();
                return null;
            }
        });
        if (work != null) {
            work.getIntent().setExtrasClassLoader(mService.getClassLoader());
            return new WrapperWorkItem(work);
        } else {
            return null;
        }
    }
}
