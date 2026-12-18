package com.callrecorderr.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int BACK = Color.rgb(10, 18, 35);
    private static final int PANEL = Color.rgb(27, 41, 63);
    private static final int GREEN = Color.rgb(65, 223, 173);
    private static final int WHITE = Color.WHITE;
    private static final int GRAY = Color.rgb(170, 187, 205);
    private static final int RED = Color.rgb(255, 108, 121);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaRecorder recorder;
    private MediaPlayer player;
    private File activeFile;
    private File playingFile;
    private long started;
    private TextView timer;
    private TextView state;
    private TextView count;
    private Button mainButton;
    private LinearLayout items;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (recorder != null) {
                timer.setText(duration((SystemClock.elapsedRealtime()-started)/1000));
                handler.postDelayed(this,250);
            }
        }
    };
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    @Override protected void onCreate(Bundle stateBundle) {
        super.onCreate(stateBundle);
        getWindow().setStatusBarColor(BACK);
        getWindow().setNavigationBarColor(BACK);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACK);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22),dp(28),dp(22),dp(26));
        scroll.addView(root);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((v, insets)->{
                android.graphics.Insets bar = insets.getInsets(WindowInsets.Type.systemBars());
                root.setPadding(dp(22),bar.top+dp(18),dp(22),bar.bottom+dp(24));
                return insets;
            });
        }
        TextView brand=text("CALL RECORDERR",14,GREEN,true);
        brand.setLetterSpacing(0.12f);
        root.addView(brand);
        TextView heading=text("Record what matters.",28,WHITE,true);
        heading.setPadding(0,dp(14),0,dp(3));
        root.addView(heading);
        TextView detail=text("Private microphone recordings stored on this device.",14,GRAY,false);
        root.addView(detail);
        LinearLayout panel=box();
        LinearLayout.LayoutParams panelParam=new LinearLayout.LayoutParams(-1,-2);
        panelParam.setMargins(0,dp(25),0,dp(22));
        root.addView(panel,panelParam);
        state=text("READY TO RECORD",12,GREEN,true);
        state.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(state);
        timer=text("00:00",58,WHITE,true);
        timer.setGravity(Gravity.CENTER);
        timer.setPadding(0,dp(8),0,dp(8));
        panel.addView(timer);
        mainButton=button("Start recording",GREEN,BACK);
        panel.addView(mainButton);
        mainButton.setOnClickListener(v->{
            if(recorder!=null) stopRecording(true);
            else askToRecord();
        });
        TextView limit=text("Microphone only — not automatic cellular call recording.",12,GRAY,false);
        limit.setGravity(Gravity.CENTER);
        limit.setPadding(0,dp(14),0,0);
        panel.addView(limit);
        LinearLayout header=new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(header);
        TextView libraryTitle=text("Your recordings",19,WHITE,true);
        header.addView(libraryTitle,new LinearLayout.LayoutParams(0,-2,1));
        count=text("0 files",12,GRAY,false);
        header.addView(count);
        items=new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        root.addView(items);
        refresh();
    }
    private TextView text(String s,int size,int col,boolean bold){
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(col);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    private LinearLayout box(){
        LinearLayout b=new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(20),dp(21),dp(20),dp(21));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(PANEL);bg.setCornerRadius(dp(22));
        b.setBackground(bg);return b;
    }
    private Button button(String s,int bg,int fg){
        Button b=new Button(this);
        b.setText(s);b.setTextAllCaps(false);b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setTextColor(fg);
        GradientDrawable d=new GradientDrawable();
        d.setColor(bg);d.setCornerRadius(dp(13));
        b.setBackground(d);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52));
        p.setMargins(0,dp(6),0,0);
        b.setLayoutParams(p);return b;
    }
    private void askToRecord(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) startRecording();
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},55);
    }
    @Override public void onRequestPermissionsResult(int r,String[] perms,int[] grants){
        super.onRequestPermissionsResult(r,perms,grants);
        if(r==55){
            if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)startRecording();
            else toast("Microphone permission is required.");
        }
    }
    private File dir(){
        File f=new File(getFilesDir(),"recordings");
        if(!f.isDirectory()&&!f.mkdirs())throw new IllegalStateException("Cannot make recordings directory");
        return f;
    }
    private void startRecording(){
        stopPlayback();
        try{
            activeFile=new File(dir(),"REC_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date())+".m4a");
            recorder=Build.VERSION.SDK_INT>=31?new MediaRecorder(this):new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(activeFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            started=SystemClock.elapsedRealtime();
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            mainButton.setText("Stop & save");
            mainButton.setBackgroundTintList(ColorStateList.valueOf(RED));
            state.setText("● RECORDING");
            state.setTextColor(RED);
            handler.post(tick);
        }catch(Exception ex){
            if(recorder!=null){try{recorder.reset();}catch(Exception ignored){} recorder.release();recorder=null;}
            if(activeFile!=null)activeFile.delete();
            activeFile=null;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            toast("Microphone recording unavailable on this device.");
        }
    }
    private void stopRecording(boolean keep){
        if(recorder==null)return;
        handler.removeCallbacks(tick);
        boolean saved=false;
        try{recorder.stop();saved=true;}catch(RuntimeException ex){saved=false;}
        try{recorder.reset();}catch(Exception ignored){}
        recorder.release();recorder=null;
        if((!keep||!saved)&&activeFile!=null)activeFile.delete();
        activeFile=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mainButton.setText("Start recording");
        mainButton.setBackgroundTintList(ColorStateList.valueOf(GREEN));
        state.setText("READY TO RECORD");
        state.setTextColor(GREEN);
        timer.setText("00:00");
        if(keep)toast(saved?"Recording saved":"Recording was too short to save");
        refresh();
    }
    private static String duration(long s){
        return String.format(Locale.US,"%02d:%02d",s/60,s%60);
    }
    private void refresh(){
        items.removeAllViews();
        File[] list=dir().listFiles((d,name)->name.endsWith(".m4a"));
        if(list==null)list=new File[0];
        Arrays.sort(list,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        count.setText(list.length+" files");
        if(list.length==0){
            TextView empty=text("No recordings yet. Tap Start recording to create one.",14,GRAY,false);
            empty.setPadding(0,dp(26),0,0);items.addView(empty);return;
        }
        for(File file:list)addItem(file);
    }
    private void addItem(File file){
        LinearLayout card=box();
        card.setPadding(dp(16),dp(15),dp(16),dp(15));
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);
        cp.setMargins(0,dp(12),0,0);
        items.addView(card,cp);
        TextView name=text(file.getName(),13,WHITE,true);
        name.setMaxLines(2);card.addView(name);
        String date=new SimpleDateFormat("dd MMM yyyy • hh:mm a",Locale.getDefault()).format(new Date(file.lastModified()));
        TextView meta=text(date+"   ·   "+Math.max(1,file.length()/1024)+" KB",12,GRAY,false);
        meta.setPadding(0,dp(5),0,dp(8));card.addView(meta);
        LinearLayout actions=new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);card.addView(actions);
        Button play=smallButton("Play",GREEN,BACK);
        actions.addView(play,new LinearLayout.LayoutParams(0,dp(42),1));
        play.setOnClickListener(v->play(file));
        Button share=smallButton("Share",Color.rgb(65,83,109),WHITE);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(42),1);
        sp.setMargins(dp(7),0,dp(7),0);actions.addView(share,sp);
        share.setOnClickListener(v->share(file));
        Button delete=smallButton("Delete",Color.rgb(90,45,57),WHITE);
        actions.addView(delete,new LinearLayout.LayoutParams(0,dp(42),1));
        delete.setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle("Delete recording?")
            .setMessage("This action cannot be undone.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Delete",(d,w)->{if(file.equals(playingFile))stopPlayback();if(!file.delete())toast("Unable to delete file.");refresh();})
            .show());
    }
    private Button smallButton(String s,int bg,int fg){
        Button b=new Button(this);b.setText(s);b.setTextAllCaps(false);b.setTextSize(12);
        b.setTextColor(fg);b.setPadding(0,0,0,0);
        GradientDrawable d=new GradientDrawable();d.setColor(bg);d.setCornerRadius(dp(10));
        b.setBackground(d);return b;
    }
    private void play(File f){
        if(f.equals(playingFile)){stopPlayback();toast("Stopped playback");return;}
        stopPlayback();
        try{
            player=new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.setOnCompletionListener(p->stopPlayback());
            player.prepare();player.start();playingFile=f;
            toast("Playing recording");
        }catch(Exception e){stopPlayback();toast("Cannot play recording");}
    }
    private void share(File f){
        try{
            Uri uri=FileProvider.getUriForFile(this,"com.callrecorderr.app.files",f);
            Intent send=new Intent(Intent.ACTION_SEND);
            send.setType("audio/mp4");
            send.putExtra(Intent.EXTRA_STREAM,uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send,"Share recording"));
        }catch(Exception ex){toast("Sharing unavailable");}
    }
    private void stopPlayback(){
        if(player!=null){try{player.stop();}catch(Exception ignored){}player.release();}
        player=null;playingFile=null;
    }
    private void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    @Override protected void onStop(){
        super.onStop();
        if(recorder!=null)stopRecording(true);
        stopPlayback();
    }
    @Override protected void onDestroy(){
        handler.removeCallbacks(tick);
        stopPlayback();
        super.onDestroy();
    }
}
