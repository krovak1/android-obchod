package cz.marek.appforge;

import android.app.Application;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Store.init(this);
        Notes.channels(this);
        CheckJob.plan(this, false);
    }
}
