package com.sangluo.onestep;

import com.sangluo.onestep.system.root.ShellCommandResult;

interface IShizukuCommonService {
    IBinder getService(String serviceName);

    ShellCommandResult run(String command, int timeoutSeconds);

    boolean hasConfirmedRootAccess();

    boolean setPhoneDisplayPower(boolean on);

    boolean isPhoneDisplayPowerOn();

    boolean runShellCommand(String command, int timeoutSeconds);

    void destroy();
}