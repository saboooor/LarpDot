package ca.saboor.larpdot.service;

interface IStatusBarIconBlacklist {
    String getBlacklist() = 0;
    boolean setBlacklist(String value) = 1;
    void destroy() = 16777114;
}
