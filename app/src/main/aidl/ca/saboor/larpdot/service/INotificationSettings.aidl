package ca.saboor.larpdot.service;

import android.app.NotificationChannel;

interface INotificationSettings {
    boolean canPromote(String pkg, int uid) = 0;
    boolean setPromotion(String pkg, int uid, boolean promote) = 1;
    int promotionMode(String pkg, int uid) = 2;
    boolean setPromotionMode(String pkg, int uid, int mode) = 3;
    NotificationChannel getChannel(String pkg, int uid, String channelId) = 4;
    NotificationChannel setImportance(String pkg, int uid, in NotificationChannel channel, int importance, boolean lock) = 5;
    void destroy() = 16777114;
}
