package com.win11.taskmanager;

interface ITmUserService {
    void destroy() = 16777114;
    void exit() = 1;
    String getInfo() = 2;
    String forceStop(String pkg) = 3;
    String getProcessesRss() = 4;
}
