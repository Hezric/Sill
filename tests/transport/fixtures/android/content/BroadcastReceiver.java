package android.content;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public abstract class BroadcastReceiver {
    private boolean ordered;
    private PendingResult pendingResult;

    public abstract void onReceive(Context context, Intent intent);

    public final PendingResult goAsync() {
        ordered = false;
        pendingResult = new PendingResult();
        return pendingResult;
    }

    public final boolean isOrderedBroadcast() {
        return ordered;
    }

    public void setOrderedForTest(boolean value) {
        ordered = value;
    }

    public PendingResult lastPendingResult() {
        return pendingResult;
    }

    public static class PendingResult {
        private final CountDownLatch finished = new CountDownLatch(1);
        private int resultCode;
        private String resultData;
        private int finishCount;

        public final void setResultCode(int code) {
            resultCode = code;
        }

        public final int getResultCode() {
            return resultCode;
        }

        public final void setResultData(String data) {
            resultData = data;
        }

        public final String getResultData() {
            return resultData;
        }

        public final void finish() {
            finishCount++;
            finished.countDown();
        }

        public boolean await(long millis) throws InterruptedException {
            return finished.await(millis, TimeUnit.MILLISECONDS);
        }

        public int finishCount() {
            return finishCount;
        }

        public String resultData() {
            return resultData;
        }
    }
}
