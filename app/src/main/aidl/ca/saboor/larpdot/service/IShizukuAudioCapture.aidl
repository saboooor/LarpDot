package ca.saboor.larpdot.service;

interface IShizukuAudioCapture {
    boolean start(int bandCount) = 0;
    float[] readBands() = 1;
    void destroy() = 16777114;
}
