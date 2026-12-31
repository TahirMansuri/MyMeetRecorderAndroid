package io.github.tahirmansuri.meetrecorder.shell;

import android.annotation.SuppressLint;
import android.app.Application;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.os.Process;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * A plain Java process has no app around it, but the sound classes ask who is calling.
 * This answers "the shell", which is true. The technique comes from scrcpy (Apache 2.0).
 */
@SuppressLint({"PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi"})
final class ShellContext extends ContextWrapper {
    static final String NAME = "com.android.shell";

    private ShellContext(Context base) {
        super(base);
    }

    static Context create() throws Exception {
        Class<?> type = Class.forName("android.app.ActivityThread");
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object thread = constructor.newInstance();
        set(type, thread, "sCurrentActivityThread", thread);
        set(type, thread, "mSystemThread", true);
        Context system = (Context) type.getDeclaredMethod("getSystemContext").invoke(thread);
        ShellContext context = new ShellContext(system);
        try {
            Application application = new Application();
            Field base = ContextWrapper.class.getDeclaredField("mBase");
            base.setAccessible(true);
            base.set(application, context);
            set(type, thread, "mInitialApplication", application);

            Class<?> bindType = Class.forName("android.app.ActivityThread$AppBindData");
            Constructor<?> bindConstructor = bindType.getDeclaredConstructor();
            bindConstructor.setAccessible(true);
            Object bind = bindConstructor.newInstance();
            ApplicationInfo info = new ApplicationInfo();
            info.packageName = NAME;
            set(bindType, bind, "appInfo", info);
            set(type, thread, "mBoundApplication", bind);
        } catch (Throwable error) {
            // Only some Android versions look at these.
            System.out.println("context: " + error);
        }
        return context;
    }

    private static void set(Class<?> type, Object object, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    @Override public String getPackageName() { return NAME; }
    @Override public String getOpPackageName() { return NAME; }
    @Override public Context getApplicationContext() { return this; }
    @Override public Context createPackageContext(String name, int flags) { return this; }

    @Override
    public AttributionSource getAttributionSource() {
        return new AttributionSource.Builder(Process.myUid()).setPackageName(NAME).build();
    }
}
