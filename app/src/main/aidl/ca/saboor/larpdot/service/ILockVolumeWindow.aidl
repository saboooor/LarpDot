package ca.saboor.larpdot.service;

import android.os.ResultReceiver;

interface ILockVolumeWindow {
    oneway void watch(in ResultReceiver result) = 0;
    void destroy() = 16777114;
}
