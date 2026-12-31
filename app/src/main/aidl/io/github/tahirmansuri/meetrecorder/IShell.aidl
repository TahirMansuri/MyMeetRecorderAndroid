package io.github.tahirmansuri.meetrecorder;

interface IShell {
    void destroy() = 16777114;      // the number Shizuku calls to end the service
    String start(String apk, String folder) = 1;
}
