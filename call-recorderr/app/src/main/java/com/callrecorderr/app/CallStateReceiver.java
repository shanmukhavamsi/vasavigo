package com.callrecorderr.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

public final class CallStateReceiver extends BroadcastReceiver {
    public static final String PREFS = "call_recorderr_settings";
    public static final String ENABLED = "call_prompts_enabled";

    @Override public void onReceive(Context context, Intent intent) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) return;
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) return;
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(ENABLED, false)) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (state == null) return;
        long now = System.currentTimeMillis();
        String previous = prefs.getString("last_phone_state", "");
        long previousTime = prefs.getLong("last_event_time", 0L);
        // Double broadcasts can occur with multi-SIM / call-log privilege. Suppress
        // only immediate duplicates, not the next real call after process death.
        if (state.equals(previous) && now - previousTime < 900L) return;
        prefs.edit().putString("last_phone_state", state)
                .putLong("last_event_time", now)
                .putString("last_call_event", state)
                .apply();
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            prefs.edit().putBoolean("saw_incoming", true).apply();
            CallPrompt.show(context, true);
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
            // Dialers can suppress the ringing overlay. Offer another opportunity
            // once the call is connected, for incoming *and* outgoing calls.
            if (!RecordingService.recording)
                CallPrompt.show(context, prefs.getBoolean("saw_incoming", false));
        } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            prefs.edit().putBoolean("saw_incoming", false).apply();
            CallPrompt.hide(context);
            if (RecordingService.recording && RecordingService.stopWhenCallEnds)
                RecordingService.end(context);
        }
    }

    public static final class CallPrompt {
        private static final String CHANNEL = "call_prompts_v2_1";
        private static final int NOTIFICATION_ID = 4202;
        private static View overlay;
        private static WindowManager window;
        private static int dp(Context c,int x){
            return (int)(x*c.getResources().getDisplayMetrics().density+0.5f);
        }
        private static GradientDrawable bg(int color,int radius,Context ctx) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(color);d.setCornerRadius(dp(ctx,radius));return d;
        }
        private static TextView t(Context c,String s,int sp,int color,boolean bold){
            TextView v=new TextView(c);
            v.setText(s);v.setTextSize(sp);v.setTextColor(color);
            if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;
        }
        private static Intent recordingIntent(Context c) {
            return new Intent(c, MainActivity.class)
                .setAction(MainActivity.ACTION_VOICE_FROM_CALL_POPUP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP |
                          Intent.FLAG_ACTIVITY_CLEAR_TOP);
        }
        public static void show(Context ctx, boolean incoming) {
            android.content.SharedPreferences prefs =
                    ctx.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
            if (!prefs.getBoolean(ENABLED,false))return;
            String heading = incoming ? "Incoming / active call" : "Outgoing / active call";
            String desc = "Voice note may be muted in calls. Use Phone Record for both voices.";
            NotificationManager nm =
                    (NotificationManager)ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Voice recorder prompts", NotificationManager.IMPORTANCE_HIGH));
            boolean notifications = Build.VERSION.SDK_INT < 33 ||
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
            prefs.edit().putString("last_popup_result",
                    notifications ? "Notification allowed" : "Notifications blocked").apply();
            if (notifications) {
                PendingIntent open=PendingIntent.getActivity(ctx,99,recordingIntent(ctx),
                        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                Notification n = new Notification.Builder(ctx,CHANNEL)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("Call Recorderr · " + heading)
                        .setContentText(desc).setAutoCancel(true)
                        .setCategory(Notification.CATEGORY_REMINDER)
                        .setPriority(Notification.PRIORITY_HIGH)
                        .setContentIntent(open)
                        .addAction(new Notification.Action.Builder(null,"Voice recorder",open).build())
                        .build();
                nm.notify(NOTIFICATION_ID,n);
            }
            if (Build.VERSION.SDK_INT < 23 || !Settings.canDrawOverlays(ctx)) {
                prefs.edit().putString("last_popup_result",
                    notifications ? "Notification posted; floating window permission missing" :
                            "No popup: allow notifications or Display over other apps").apply();
                return;
            }
            try {
                hideOverlay();
                window=(WindowManager)ctx.getApplicationContext()
                        .getSystemService(Context.WINDOW_SERVICE);
                LinearLayout wrap=new LinearLayout(ctx);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setPadding(dp(ctx,18),dp(ctx,16),dp(ctx,18),dp(ctx,16));
                GradientDrawable dark= new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[]{0xFF193743,0xFF0B172B});
                dark.setCornerRadius(dp(ctx,22));
                dark.setStroke(dp(ctx,1),0xFF2B6266);
                wrap.setBackground(dark);
                LinearLayout top=new LinearLayout(ctx);
                top.setGravity(Gravity.CENTER_VERTICAL);
                TextView dot=t(ctx,"●",20,0xFF48E3AE,true);
                top.addView(dot);
                TextView name=t(ctx,"   CALL RECORDERR",13,0xFFC9FFF0,true);
                top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                TextView dismiss=t(ctx,"✕",20,0xFFB1C3CE,true);
                dismiss.setPadding(dp(ctx,12),0,dp(ctx,4),0);
                dismiss.setOnClickListener(v->hideOverlay());
                top.addView(dismiss);
                wrap.addView(top);
                TextView title=t(ctx,heading,22,Color.WHITE,true);
                title.setPadding(0,dp(ctx,9),0,0);
                wrap.addView(title);
                TextView sub=t(ctx,desc,12,0xFFB1C3CE,false);
                sub.setPadding(0,dp(ctx,5),0,dp(ctx,12));
                wrap.addView(sub);
                Button record=new Button(ctx);
                record.setAllCaps(false);
                record.setText("●  Start voice recorder");
                record.setTextColor(0xFF09221D);
                record.setTextSize(14);
                record.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
                record.setBackground(bg(0xFF43E2AF,14,ctx));
                wrap.addView(record,new LinearLayout.LayoutParams(-1,dp(ctx,49)));
                record.setOnClickListener(v->{
                    hideOverlay();
                    try{ctx.startActivity(recordingIntent(ctx));}
                    catch(Exception ex){
                        Toast.makeText(ctx,"Tap the Call Recorderr notification",
                            Toast.LENGTH_LONG).show();
                    }
                });
                overlay=wrap;
                WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
                                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT);
                lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
                lp.y=dp(ctx,54);
                window.addView(overlay,lp);
                prefs.edit().putString("last_popup_result", "Floating window shown").apply();
            } catch (Exception error) {
                overlay=null;window=null;
                prefs.edit().putString("last_popup_result",
                    "Floating window blocked by Android / phone dialer").apply();
                // The notification is an alternative entry point if Android allows it.
            }
        }
        private static void hideOverlay() {
            if (window!=null&&overlay!=null) {
                try {window.removeViewImmediate(overlay);}catch(Exception ignored){}
            }
            window=null;overlay=null;
        }
        public static void hide(Context ctx) {
            hideOverlay();
            NotificationManager nm=(NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.cancel(NOTIFICATION_ID);
        }
    }
}
