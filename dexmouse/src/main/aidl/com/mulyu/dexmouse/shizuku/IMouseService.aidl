package com.mulyu.dexmouse.shizuku;

interface IMouseService {
    boolean startMouse(String registerJson);
    void inject(String commandJson);
    boolean startMonitor(String eventNode);
    void stopMonitor();
    void setMouseMode(boolean enabled);
    boolean isMouseMode();
    boolean isAlive();
    void destroy();
}
