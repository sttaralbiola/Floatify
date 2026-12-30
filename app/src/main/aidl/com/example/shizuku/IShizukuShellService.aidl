package com.example.shizuku;

import android.view.MotionEvent;

interface IShizukuShellService {
    // Reserved transaction required by Shizuku UserService teardown
    void destroy() = 16777114;

    String execCommand(String command) = 1;
    String execCommandWithCode(String command) = 2;
    int getServerUid() = 3;
    boolean injectMotionEvent(int displayId, in MotionEvent event) = 4;
    boolean injectKeyEvent(int displayId, int keyCode) = 5;
    String launchApp(String component, int displayId, boolean freeformMode, int left, int top, int right, int bottom) = 6;
    String enableFreeformFlags() = 7;
    String getFreeformStatus() = 8;
    String whitelistPackage(String packageName) = 9;
}
