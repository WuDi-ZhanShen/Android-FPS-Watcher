package android.app;

import android.os.Parcel;
import android.os.Parcelable;

import java.util.List;

public class ActivityTaskManager {

    public static ActivityTaskManager getInstance() {
        throw new UnsupportedOperationException();
    }

    public List<ActivityManager.RunningTaskInfo> getTasks(int maxNum) {
        throw new UnsupportedOperationException();
    }

    public static class RootTaskInfo extends TaskInfo implements Parcelable {


        protected RootTaskInfo(Parcel in) {
        }

        public static final Creator<RootTaskInfo> CREATOR = new Creator<RootTaskInfo>() {
            @Override
            public RootTaskInfo createFromParcel(Parcel in) {
                return new RootTaskInfo(in);
            }

            @Override
            public RootTaskInfo[] newArray(int size) {
                return new RootTaskInfo[size];
            }
        };

        @Override
        public int describeContents() {
            return 0;
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
        }
    }
}
