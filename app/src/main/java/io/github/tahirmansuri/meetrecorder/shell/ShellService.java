package io.github.tahirmansuri.meetrecorder.shell;


import java.io.File;

import io.github.tahirmansuri.meetrecorder.IShell;

/** Runs with the rights that Shizuku has, and starts the sound test in a process of its own. */
public final class ShellService extends IShell.Stub {
    public ShellService() {}

    @Override
    public void destroy() {
        System.exit(0);
    }

    /** Returns an empty text, or what went wrong. */
    @Override
    public String start(String apk, String folder) {
        try {
            ProcessBuilder builder = new ProcessBuilder("app_process", "/system/bin", SoundTest.class.getName(), folder);
            builder.environment().put("CLASSPATH", apk);
            builder.redirectErrorStream(true);
            builder.redirectOutput(new File(folder, "log.txt"));
            builder.start();
            return "";
        } catch (Throwable error) {
            return String.valueOf(error);
        }
    }
}
