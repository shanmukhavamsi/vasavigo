package com.callrecorderr.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.AudioAttributes;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    public static final String ACTION_VOICE_FROM_CALL_POPUP = "com.callrecorderr.app.VOICE_FROM_CALL_POPUP";
    private static final int MIC_REQ=71, PHONE_REQ=72, NOTIF_REQ=73, PICK_AUDIO_REQ=74;
    private static final int BG=0xFF071322, PANEL=0xFF13263A, SURFACE=0xFF1C3348;
    private static final int TEXT=0xFFF5FEFC, MUTED=0xFFA9BFCC, MINT=0xFF4BE5B2;
    private static final int BLUE=0xFF52B8ED, RED=0xFFFF657E;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView timer,status,badge,fileCount,overlayHint,callDiagnostics,audioHealth;
    private Button recordButton,overlayButton;
    private Switch callSwitch;
    private LinearLayout files;
    private WaveView wave;
    private boolean pendingVoiceFromPopup=false,refreshingSwitch=false,wasRecording=false;
    private MediaPlayer player;
    private File playing;
    private final Runnable refreshClock = new Runnable(){
        @Override public void run(){
            boolean on=RecordingService.recording;
            if(on && RecordingService.startedAt>0){
                timer.setText(format((SystemClock.elapsedRealtime()-RecordingService.startedAt)/1000));
            }else timer.setText("00:00");
            wave.setActive(on);
            updateAudioHealth();
            if(on!=wasRecording){
                wasRecording=on;syncRecorderUi();loadFiles();
            }
            handler.postDelayed(this,350);
        }
    };
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+0.5f);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private GradientDrawable gradient(int[] colors,int radius){
        GradientDrawable g=new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,colors);
        g.setCornerRadius(dp(radius));return g;
    }
    private TextView text(String s,int sp,int color,boolean strong){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);
        t.setIncludeFontPadding(true);
        if(strong)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private LinearLayout vertical(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    private LinearLayout horizontal(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    private LinearLayout.LayoutParams margins(int width,int height,int l,int t,int r,int b){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height);
        p.setMargins(dp(l),dp(t),dp(r),dp(b));return p;
    }
    private Button button(String title,int bg,int fg){
        Button b=new Button(this);
        b.setText(title);b.setAllCaps(false);b.setTextSize(14);
        b.setTextColor(fg);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setPadding(dp(10),0,dp(10),0);
        b.setBackground(shape(bg,14));return b;
    }
    private TextView chip(String s,int fg,int bg){
        TextView c=text(s,11,fg,true);
        c.setLetterSpacing(0.045f);
        c.setGravity(Gravity.CENTER);c.setPadding(dp(11),dp(7),dp(11),dp(7));
        c.setBackground(shape(bg,25));return c;
    }

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        buildUI();onIntent(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);onIntent(intent);
    }
    private void onIntent(Intent intent){
        if(intent!=null && ACTION_VOICE_FROM_CALL_POPUP.equals(intent.getAction())){
            pendingVoiceFromPopup=true;
            intent.setAction(null);
            handler.postDelayed(this::recordVoiceFromPopup,150);
        } else if (intent != null && Intent.ACTION_SEND.equals(intent.getAction())
                && intent.getType()!=null && intent.getType().startsWith("audio/")) {
            Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if(uri!=null) importAudio(uri);
            intent.setAction(null);
        }
    }
    @Override protected void onResume(){
        super.onResume();syncPermissions();syncRecorderUi();loadFiles();
        handler.removeCallbacks(refreshClock);handler.post(refreshClock);
    }
    @Override protected void onPause(){
        handler.removeCallbacks(refreshClock);
        super.onPause();
    }

    private void buildUI(){
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=vertical();root.setPadding(dp(22),dp(28),dp(22),dp(36));
        scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35){
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars());
                root.setPadding(dp(22),dp(20)+i.top,dp(22),dp(30)+i.bottom);
                return insets;
            });
        }
        LinearLayout brand=horizontal();
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        brand.addView(logo,new LinearLayout.LayoutParams(dp(51),dp(51)));
        LinearLayout brandText=vertical();
        TextView brandName=text("CALL RECORDERR",15,TEXT,true);
        brandName.setLetterSpacing(0.11f);
        brandText.addView(brandName);
        TextView brandSub=text("PERSONAL AUDIO STUDIO",10,MINT,true);
        brandSub.setLetterSpacing(0.13f);
        brandText.addView(brandSub);
        brand.addView(brandText,margins(0,-2,12,0,0,0));
        ((LinearLayout.LayoutParams)brandText.getLayoutParams()).weight=1;
        brand.addView(chip("100% OFFLINE",MINT,0xFF143A3B));
        root.addView(brand);
        TextView title=text("Capture it.\nKeep it close.",33,TEXT,true);
        title.setLineSpacing(dp(1),1f);
        root.addView(title,margins(-1,-2,0,dp(29),0,0));
        TextView intro=text("Record moments, organize audio and stay in control.",14,MUTED,false);
        root.addView(intro,margins(-1,-2,0,dp(8),0,0));

        LinearLayout hero=vertical();
        hero.setPadding(dp(20),dp(18),dp(20),dp(22));
        hero.setBackground(gradient(new int[]{0xFF193F46,0xFF143147,0xFF0F2239},25));
        root.addView(hero,margins(-1,-2,0,25,0,0));
        LinearLayout heroHeader=horizontal();
        status=text("●  READY TO RECORD",12,MINT,true);
        status.setLetterSpacing(0.07f);
        heroHeader.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        badge=chip("MIC",MINT,0xFF22544D);
        heroHeader.addView(badge);
        hero.addView(heroHeader);
        timer=text("00:00",54,TEXT,true);
        timer.setGravity(Gravity.CENTER);
        timer.setLetterSpacing(0.02f);
        hero.addView(timer,margins(-1,-2,0,18,0,0));
        wave=new WaveView(this);
        hero.addView(wave,margins(-1,dp(62),0,8,0,15));
        recordButton=button("●   Start recording",MINT,0xFF062A22);
        hero.addView(recordButton,new LinearLayout.LayoutParams(-1,dp(57)));
        recordButton.setOnClickListener(v->{
            if(RecordingService.recording) {
                RecordingService.end(this);
                handler.postDelayed(()->{syncRecorderUi();loadFiles();},350);
            } else {
                pendingVoiceFromPopup=false;
                ensureMicrophone();
            }
        });
        TextView note=text("Microphone capture · Device-only storage · No uploads",11,MUTED,false);
        note.setGravity(Gravity.CENTER);
        hero.addView(note,margins(-1,-2,0,13,0,0));
        audioHealth = text("Sound check: record your voice for 10 seconds outside a call.", 12, 0xFFCCE6E8, false);
        audioHealth.setLineSpacing(dp(3),1f);
        audioHealth.setPadding(dp(12),dp(10),dp(12),dp(10));
        audioHealth.setBackground(shape(0xFF133741,12));
        hero.addView(audioHealth,margins(-1,-2,0,13,0,0));

        LinearLayout assistant=vertical();
        assistant.setPadding(dp(18),dp(19),dp(18),dp(19));
        assistant.setBackground(shape(PANEL,23));
        root.addView(assistant,margins(-1,-2,0,12,0,0));
        LinearLayout assistantHeader=horizontal();
        LinearLayout assistantLabel=vertical();
        assistantLabel.addView(text("Call assistant",19,TEXT,true));
        assistantLabel.addView(text("Tap to start a voice note during calls",12,MUTED,false),
                margins(-1,-2,0,5,0,0));
        assistantHeader.addView(assistantLabel,new LinearLayout.LayoutParams(0,-2,1));
        callSwitch=new Switch(this);
        callSwitch.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));
        assistantHeader.addView(callSwitch);
        assistant.addView(assistantHeader);
        TextView callNotice=text("Incoming and outgoing calls can show a Voice Recorder prompt. Tapping it starts a regular microphone voice note (REC_ file); it auto-stops when the call ends. Android may mute microphone input during cellular calls, leaving a silent voice note. This is not two-way call recording.",12,0xFFC2D4DE,false);
        callNotice.setLineSpacing(dp(3),1f);
        assistant.addView(callNotice,margins(-1,-2,0,14,0,0));
        LinearLayout tags=horizontal();
        tags.addView(chip("INCOMING",MINT,0xFF214743));
        tags.addView(chip("OUTGOING",BLUE,0xFF19394D),margins(-2,-2,8,0,0,0));
        assistant.addView(tags,margins(-1,-2,0,12,0,0));
        overlayButton=button("Enable popup over other apps",0xFF2C535A,TEXT);
        assistant.addView(overlayButton,margins(-1,dp(48),0,16,0,0));
        overlayButton.setOnClickListener(v->{
            Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:"+getPackageName()));
            try{startActivity(i);}catch(Exception e){
                Toast.makeText(this,"Open Android Settings > Apps > Display over other apps",
                        Toast.LENGTH_LONG).show();
            }
        });
        overlayHint=text("Requires 'Display over other apps' and Phone permission",11,MUTED,false);
        assistant.addView(overlayHint,margins(-1,-2,0,8,0,0));

        Button testPopup=button("Test recording popup",0xFF285561,TEXT);
        assistant.addView(testPopup,margins(-1,dp(48),0,15,0,0));
        testPopup.setOnClickListener(v->{
            boolean enabled=getSharedPreferences(CallStateReceiver.PREFS,MODE_PRIVATE)
                    .getBoolean(CallStateReceiver.ENABLED,false);
            if(!enabled){
                new AlertDialog.Builder(this).setTitle("Enable Call assistant first")
                    .setMessage("Turn on Call assistant, grant Phone permission, then test the popup.")
                    .setPositiveButton("OK",(d,w)->{}).show();
                return;
            }
            boolean overlayAllowed=Build.VERSION.SDK_INT>=23&&Settings.canDrawOverlays(this);
            boolean canNotify=Build.VERSION.SDK_INT<33||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        ==PackageManager.PERMISSION_GRANTED;
            if(!overlayAllowed&&!canNotify){
                Toast.makeText(this,"Allow popup access or notifications first",
                        Toast.LENGTH_LONG).show();
                return;
            }
            CallStateReceiver.CallPrompt.show(this,false);
            handler.postDelayed(this::showCallDiagnostics,500);
        });
        callDiagnostics=text("",12,MUTED,false);
        callDiagnostics.setLineSpacing(dp(4),1f);
        callDiagnostics.setPadding(dp(12),dp(12),dp(12),dp(12));
        callDiagnostics.setBackground(shape(0xFF102B40,12));
        assistant.addView(callDiagnostics,margins(-1,-2,0,14,0,0));
        callSwitch.setOnCheckedChangeListener((v,checked)->{
            if(refreshingSwitch)return;
            if(checked)showCallDisclosure();
            else {
                getSharedPreferences(CallStateReceiver.PREFS,MODE_PRIVATE).edit()
                        .putBoolean(CallStateReceiver.ENABLED,false).apply();
                CallStateReceiver.CallPrompt.hide(this);
                syncPermissions();
            }
        });

        LinearLayout listHeader=horizontal();
        TextView libraryTitle=text("Your recordings",20,TEXT,true);
        listHeader.addView(libraryTitle,new LinearLayout.LayoutParams(0,-2,1));
        fileCount=chip("0 FILES",MUTED,SURFACE);
        listHeader.addView(fileCount);
        root.addView(listHeader,margins(-1,-2,0,29,0,5));
        TextView nativeHelp=text("For clear audio from both people: tap Record in Phone by Google while connected. Then share the saved call into Call Recorderr, or import it below.",12,MUTED,false);
        nativeHelp.setLineSpacing(dp(3),1f);
        root.addView(nativeHelp,margins(-1,-2,0,11,0,0));
        Button importButton=button("↓  Import Phone recording",0xFF235246,MINT);
        root.addView(importButton,margins(-1,dp(49),0,12,0,9));
        importButton.setOnClickListener(v->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("audio/*");
            pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try{startActivityForResult(pick,PICK_AUDIO_REQ);}
            catch(Exception ex){Toast.makeText(this,"No audio file picker available",Toast.LENGTH_LONG).show();}
        });
        files=vertical();root.addView(files);
        TextView foot=text("Your audio stays on this device until you choose to share it. Respect recording consent and local law.",11,0xFF859DB0,false);
        foot.setGravity(Gravity.CENTER);
        foot.setLineSpacing(dp(3),1f);
        root.addView(foot,margins(-1,-2,4,27,4,0));
    }
    private void showCallDisclosure(){
        new AlertDialog.Builder(this)
            .setTitle("Enable call assistant?")
            .setMessage("Call Recorderr will detect ringing and active calls to show an optional Record prompt. It does not read your contacts, phone numbers or call logs. Recording uses the microphone and may not include the other caller's voice. Please obtain any legally required consent.")
            .setPositiveButton("Enable",(d,w)->{
                if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                        ==PackageManager.PERMISSION_GRANTED)enableCallPrompts();
                else requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},PHONE_REQ);
            })
            .setNegativeButton("Cancel",(d,w)->syncPermissions())
            .show();
    }
    private void enableCallPrompts(){
        getSharedPreferences(CallStateReceiver.PREFS,MODE_PRIVATE).edit()
                .putBoolean(CallStateReceiver.ENABLED,true).apply();
        syncPermissions();
        if(Build.VERSION.SDK_INT>=33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                !=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIF_REQ);
    }
    private void syncPermissions(){
        if(callSwitch==null)return;
        boolean on=getSharedPreferences(CallStateReceiver.PREFS,MODE_PRIVATE)
                .getBoolean(CallStateReceiver.ENABLED,false);
        refreshingSwitch=true;callSwitch.setChecked(on);refreshingSwitch=false;
        boolean overlay=Build.VERSION.SDK_INT>=23 && Settings.canDrawOverlays(this);
        overlayButton.setText(overlay?"✓  Popup permission enabled":"Allow popup over other apps");
        overlayButton.setBackground(shape(overlay?0xFF215B4C:0xFF30546D,14));
        overlayHint.setText(on
            ? (overlay ? "Popup permission granted · the phone dialer may still block floating windows"
                       : "Allow Display over other apps for floating prompts")
            : "Enable Call assistant to detect incoming/outgoing calls");
        showCallDiagnostics();
    }
    private void showCallDiagnostics(){
        if(callDiagnostics==null)return;
        android.content.SharedPreferences settings=
                getSharedPreferences(CallStateReceiver.PREFS,MODE_PRIVATE);
        boolean assistant=settings.getBoolean(CallStateReceiver.ENABLED,false);
        boolean phone=checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                ==PackageManager.PERMISSION_GRANTED;
        boolean overlay=Build.VERSION.SDK_INT>=23&&Settings.canDrawOverlays(this);
        boolean notice=Build.VERSION.SDK_INT<33||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    ==PackageManager.PERMISSION_GRANTED;
        String last=settings.getString("last_call_event","None");
        long time=settings.getLong("last_event_time",0L);
        if(time>0){
            last += " · "+new SimpleDateFormat("dd MMM, hh:mm a",
                    Locale.getDefault()).format(new Date(time));
        }
        String message="SETUP STATUS\n"
                +(assistant?"✓":"×")+" Call assistant enabled\n"
                +(phone?"✓":"×")+" Phone permission\n"
                +(overlay?"✓":"×")+" Floating popup permission\n"
                +(notice?"✓":"×")+" Notifications allowed\n"
                +"Last phone event: "+last+"\n"
                +"Last prompt: "+settings.getString("last_popup_result","Not attempted")+
                "\n\nIf the test popup works but calls do not trigger it, check"
                +" the phone's battery/background restrictions and dialer overlay policy.";
        callDiagnostics.setText(message);
    }
    private void recordVoiceFromPopup(){
        if(!pendingVoiceFromPopup)return;
        if(RecordingService.recording) {
            pendingVoiceFromPopup=false;
            Toast.makeText(this,"Recording already in progress",Toast.LENGTH_SHORT).show();
            return;
        }
        ensureMicrophone();
    }
    private void ensureMicrophone(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            ==PackageManager.PERMISSION_GRANTED)startRecording();
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQ);
    }
    private void startRecording(){
        if(RecordingService.recording)return;
        boolean launchedFromCallPopup = pendingVoiceFromPopup;
        pendingVoiceFromPopup=false;
        stopPlayback();
        // Use the normal microphone voice-note mode for all recordings.
        // Only popup-initiated voice notes are stopped when the phone goes idle.
        RecordingService.begin(this,false,launchedFromCallPopup);
        handler.postDelayed(this::syncRecorderUi,600);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] result){
        super.onRequestPermissionsResult(code,permissions,result);
        boolean granted=result.length>0&&result[0]==PackageManager.PERMISSION_GRANTED;
        if(code==MIC_REQ){
            if(granted)startRecording();
            else {pendingVoiceFromPopup=false;Toast.makeText(this,"Microphone permission is needed",
                    Toast.LENGTH_LONG).show();}
        }else if(code==PHONE_REQ){
            if(granted)enableCallPrompts();
            else {syncPermissions();Toast.makeText(this,"Call detection permission declined",
                    Toast.LENGTH_LONG).show();}
        }else if(code==NOTIF_REQ){
            if(!granted)Toast.makeText(this,
                    "Without notifications, only permitted overlays may appear.",
                    Toast.LENGTH_LONG).show();
        }
    }
    private void updateAudioHealth(){
        if(audioHealth==null)return;
        if(RecordingService.recording){
            int samples=RecordingService.audioSamples;
            int heard=RecordingService.signalSamples;
            if(samples<4){
                audioHealth.setText("Checking real microphone input…");
                audioHealth.setTextColor(MUTED);
            } else if(heard>0){
                audioHealth.setText("✓  Microphone sound detected. This does not verify the other caller's voice.");
                audioHealth.setTextColor(MINT);
            } else {
                audioHealth.setText("⚠  No microphone sound detected. The saved recording may be silent. If you are on a call, Android may be blocking audio.");
                audioHealth.setTextColor(RED);
            }
        } else {
            String last=getSharedPreferences("audio_diagnostics",MODE_PRIVATE)
                    .getString("latest","Record yourself for 10 seconds outside a call to test audio.");
            audioHealth.setText("Audio check: "+last);
            audioHealth.setTextColor(last.startsWith("No sound")?RED:MUTED);
        }
    }
    private void syncRecorderUi(){
        if(recordButton==null)return;
        boolean on=RecordingService.recording;
        status.setText(on?"●  RECORDING IN PROGRESS":"●  READY TO RECORD");
        status.setTextColor(on?RED:MINT);
        recordButton.setText(on?"■   Stop & save recording":"●   Start recording");
        recordButton.setBackground(shape(on?RED:MINT,14));
        badge.setText(on?"LIVE":"MIC");
        wave.setActive(on);
    }
    private static String format(long sec){
        return String.format(Locale.US,"%02d:%02d",sec/60,sec%60);
    }
    private File dir(){
        File d=new File(getFilesDir(),"recordings");
        if(!d.isDirectory())d.mkdirs();return d;
    }
    private void loadFiles(){
        if(files==null)return;
        files.removeAllViews();
        File[] list=dir().listFiles((d,n)->
                n.endsWith(".m4a")||n.endsWith(".mp3")||n.endsWith(".wav")
                ||n.endsWith(".ogg")||n.endsWith(".3gp")||n.endsWith(".flac")
                ||n.endsWith(".aac")||n.endsWith(".amr")||n.endsWith(".opus")
                ||n.endsWith(".webm")||n.endsWith(".oga")||n.endsWith(".3gpp"));
        if(list==null)list=new File[0];
        Arrays.sort(list,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        fileCount.setText(list.length+" FILE"+(list.length==1?"":"S"));
        if(list.length==0){
            LinearLayout empty=vertical();
            empty.setPadding(dp(16),dp(26),dp(16),dp(26));
            empty.setGravity(Gravity.CENTER);
            empty.setBackground(shape(PANEL,20));
            TextView icon=text("◉",35,MINT,true);icon.setGravity(Gravity.CENTER);
            empty.addView(icon);
            TextView heading=text("Nothing recorded yet",16,TEXT,true);
            heading.setGravity(Gravity.CENTER);empty.addView(heading,margins(-1,-2,0,7,0,0));
            TextView hint=text("Your recordings will appear here, ready to play and share.",12,MUTED,false);
            hint.setGravity(Gravity.CENTER);empty.addView(hint,margins(-1,-2,4,6,4,0));
            files.addView(empty,margins(-1,-2,0,9,0,0));return;
        }
        for(File file:list)addRecording(file);
    }
    private String durationOf(File f){
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try(FileInputStream audio=new FileInputStream(f)){
            // An absolute path to a private file may be inaccessible to the
            // system media process. Use an already-open seekable descriptor.
            r.setDataSource(audio.getFD());
            String ms=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if(ms!=null)return format(Long.parseLong(ms)/1000);
        }catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}
        return "--:--";
    }
    private void addRecording(File f){
        LinearLayout card=vertical();
        card.setPadding(dp(15),dp(15),dp(15),dp(15));
        card.setBackground(shape(PANEL,20));
        files.addView(card,margins(-1,-2,0,10,0,0));
        LinearLayout info=horizontal();
        TextView glyph=text("♫",24,MINT,true);
        glyph.setGravity(Gravity.CENTER);
        glyph.setBackground(shape(0xFF22504B,14));
        info.addView(glyph,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout details=vertical();
        boolean call=f.getName().startsWith("CALL_");
        boolean imported=f.getName().startsWith("IMPORTED_");
        TextView name=text(imported?"Imported Phone recording":call?"Call microphone audio":"Voice recording",15,TEXT,true);
        details.addView(name);
        String stamp=new SimpleDateFormat("dd MMM yyyy · hh:mm a",
                Locale.getDefault()).format(new Date(f.lastModified()));
        TextView meta=text(stamp+"  ·  "+durationOf(f),11,MUTED,false);
        details.addView(meta,margins(-1,-2,0,6,0,0));
        info.addView(details,margins(0,-2,12,0,0,0));
        ((LinearLayout.LayoutParams)details.getLayoutParams()).weight=1;
        card.addView(info);
        String finding=getSharedPreferences("audio_diagnostics",MODE_PRIVATE)
                .getString(f.getName(), "");
        if(!finding.isEmpty()){
            TextView indicator=text(finding,11,finding.startsWith("No sound")?RED:MUTED,false);
            indicator.setLineSpacing(dp(3),1f);
            card.addView(indicator,margins(-1,-2,0,11,0,0));
        }
        LinearLayout actions=horizontal();
        card.addView(actions,margins(-1,-2,0,13,0,0));
        Button play=button(f.equals(playing)?"■ Stop":"▶ Play",0xFF235246,MINT);
        actions.addView(play,new LinearLayout.LayoutParams(0,dp(43),1));
        play.setOnClickListener(v->{
            if(f.equals(playing)){stopPlayback();loadFiles();}
            else playFile(f);
        });
        Button share=button("↗ Share",SURFACE,TEXT);
        actions.addView(share,margins(0,dp(43),7,0,0,0));
        ((LinearLayout.LayoutParams)share.getLayoutParams()).weight=1;
        share.setOnClickListener(v->shareFile(f));
        Button delete=button("Delete",0xFF3A2838,0xFFFFB8C2);
        actions.addView(delete,margins(0,dp(43),7,0,0,0));
        ((LinearLayout.LayoutParams)delete.getLayoutParams()).weight=1;
        delete.setOnClickListener(v->new AlertDialog.Builder(this)
                .setTitle("Delete recording?")
                .setMessage("This audio file will be permanently removed.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Delete",(d,w)->{
                    if(f.equals(playing))stopPlayback();
                    if(!f.delete())Toast.makeText(this,"Could not delete file",
                            Toast.LENGTH_SHORT).show();
                    getSharedPreferences("audio_diagnostics",MODE_PRIVATE).edit()
                            .remove(f.getName()).apply();
                    loadFiles();
                }).show());
    }
    private void playFile(File f){
        stopPlayback();
        if(!f.isFile()||!f.canRead()||f.length()<64){
            playbackError(f,"The saved file is empty or incomplete.");
            return;
        }
        try{
            MediaPlayer mp=new MediaPlayer();
            player=mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            // Android may open local pathname sources from a different process.
            // Using a private file descriptor fixes that access problem.
            try(FileInputStream stream=new FileInputStream(f)){
                mp.setDataSource(stream.getFD());
            }
            mp.setOnCompletionListener(done->{
                if(player==done){stopPlayback();loadFiles();}
            });
            mp.setOnPreparedListener(prepared->{
                if(player!=prepared)return;
                try{
                    prepared.start();
                    playing=f;
                    loadFiles();
                }catch(Exception e){
                    if(player==prepared)stopPlayback();
                    playbackError(f,"The device could not start audio playback.");
                }
            });
            mp.setOnErrorListener((failed,what,extra)->{
                if(player==failed){
                    stopPlayback();
                    loadFiles();
                    playbackError(f,"The device could not decode this audio (error "+what+"/"+extra+").");
                }
                return true;
            });
            mp.prepareAsync();
        }catch(Exception e){
            stopPlayback();
            playbackError(f,e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage()));
        }
    }
    private void playbackError(File f,String reason){
        String size=f.isFile()?String.format(Locale.US,"%.1f KB",f.length()/1024.0):"missing";
        new AlertDialog.Builder(this)
            .setTitle("Can't play this recording")
            .setMessage(reason+"\n\nFile: "+f.getName()+"\nSize: "+size+
                "\n\nTry an external audio player. If that cannot play it either, "
                +"the recording may be corrupt, unsupported or contain no valid audio. "
                +"A file that captured silence cannot be repaired into missing speech.")
            .setNegativeButton("Close",null)
            .setPositiveButton("Open in another player",(d,w)->openExternal(f))
            .show();
    }
    private String mimeForFile(File f){
        String n=f.getName().toLowerCase(Locale.US);
        if(n.endsWith(".mp3"))return "audio/mpeg";
        if(n.endsWith(".wav"))return "audio/wav";
        if(n.endsWith(".ogg")||n.endsWith(".oga")||n.endsWith(".opus"))return "audio/ogg";
        if(n.endsWith(".flac"))return "audio/flac";
        if(n.endsWith(".aac"))return "audio/aac";
        if(n.endsWith(".3gp")||n.endsWith(".3gpp"))return "audio/3gpp";
        if(n.endsWith(".amr"))return "audio/amr";
        if(n.endsWith(".webm"))return "audio/webm";
        return "audio/mp4";
    }
    private void openExternal(File f){
        try{
            Uri uri=FileProvider.getUriForFile(this,"com.callrecorderr.app.files",f);
            Intent i=new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri,mimeForFile(f));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i,"Choose audio player"));
        }catch(Exception ex){
            Toast.makeText(this,"No compatible audio player found. You can Share the file instead.",
                    Toast.LENGTH_LONG).show();
        }
    }
    private void shareFile(File f){
        try{
            Uri uri=FileProvider.getUriForFile(this,"com.callrecorderr.app.files",f);
            Intent i=new Intent(Intent.ACTION_SEND);
            i.setType(mimeForFile(f));i.putExtra(Intent.EXTRA_STREAM,uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i,"Share recording"));
        }catch(Exception ex){
            Toast.makeText(this,"Sharing unavailable",Toast.LENGTH_SHORT).show();
        }
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK_AUDIO_REQ && resultCode==RESULT_OK &&
                data!=null && data.getData()!=null){
            importAudio(data.getData());
        }
    }
    private String extensionForType(String mime){
        if(mime==null)return ".m4a";
        switch(mime.toLowerCase(Locale.US)){
            case "audio/mpeg": case "audio/mp3": return ".mp3";
            case "audio/wav": case "audio/x-wav": case "audio/wave":
            case "audio/vnd.wave": return ".wav";
            case "audio/ogg": case "audio/opus": case "application/ogg": return ".ogg";
            case "audio/3gpp": case "audio/3gpp2": return ".3gp";
            case "audio/amr": case "audio/amr-wb": return ".amr";
            case "audio/flac": case "audio/x-flac": return ".flac";
            case "audio/aac": case "audio/aacp": return ".aac";
            case "audio/webm": return ".webm";
            default: return ".m4a";
        }
    }
    private String extensionForUri(Uri uri,String mime){
        try(Cursor c=getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst()){
                int index=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if(index>=0){
                    String name=c.getString(index);
                    if(name!=null){
                        String lower=name.toLowerCase(Locale.US);
                        String[] extensions={".m4a",".mp4",".mp3",".wav",".ogg",
                                ".oga",".opus",".flac",".aac",".amr",".3gp",".3gpp",".webm"};
                        for(String ext:extensions)if(lower.endsWith(ext))return ext;
                    }
                }
            }
        }catch(Exception ignored){}
        return extensionForType(mime);
    }
    private String extensionFromHeader(File f,String suggested){
        byte[] header=new byte[16];
        int n;
        try(FileInputStream in=new FileInputStream(f)){n=in.read(header);}
        catch(Exception e){return suggested;}
        if(n>=8){
            String four=new String(header,0,4,java.nio.charset.StandardCharsets.US_ASCII);
            if(four.equals("RIFF"))return ".wav";
            if(four.equals("OggS"))return ".ogg";
            if(four.equals("fLaC"))return ".flac";
            if(four.startsWith("ID3"))return ".mp3";
            if(four.equals("#!AM"))return ".amr";
            String marker=new String(header,4,4,java.nio.charset.StandardCharsets.US_ASCII);
            if(marker.equals("ftyp"))return ".m4a";
        }
        return suggested;
    }
    private void importAudio(Uri uri){
        if(uri==null || !"content".equalsIgnoreCase(uri.getScheme())){
            Toast.makeText(this,"Choose a recording from Files or the Phone share sheet",Toast.LENGTH_LONG).show();
            return;
        }
        String mime=getContentResolver().getType(uri);
        if(mime!=null&&!mime.startsWith("audio/")&&!mime.equals("application/ogg")
                &&!mime.equals("application/octet-stream")){
            Toast.makeText(this,"Please choose an audio recording",Toast.LENGTH_LONG).show();
            return;
        }
        final String ext=extensionForUri(uri,mime);
        Toast.makeText(this,"Importing audio into Call Recorderr…",Toast.LENGTH_SHORT).show();
        new Thread(()->{
            File target=null;
            try {
                String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",
                        Locale.US).format(new Date());
                target=new File(dir(),"IMPORTED_"+stamp+ext);
                long total=0;
                try(InputStream in=getContentResolver().openInputStream(uri);
                    OutputStream out=new FileOutputStream(target)){
                    if(in==null)throw new java.io.IOException("Cannot open recording");
                    byte[] data=new byte[65536];
                    int n;
                    while((n=in.read(data))!=-1){
                        total+=n;
                        if(total>250L*1024L*1024L)
                            throw new java.io.IOException("Recording exceeds 250 MB");
                        out.write(data,0,n);
                    }
                }
                if(total<64)throw new java.io.IOException("Empty audio file");
                String detected=extensionFromHeader(target,ext);
                if(!detected.equals(ext)){
                    File actual=new File(dir(),target.getName().substring(0,
                            target.getName().lastIndexOf('.'))+detected);
                    if(target.renameTo(actual))target=actual;
                }
                runOnUiThread(()->{
                    Toast.makeText(this,"Recording imported",Toast.LENGTH_SHORT).show();
                    loadFiles();
                });
            }catch(Exception ex){
                if(target!=null)target.delete();
                runOnUiThread(()->Toast.makeText(this,
                        "Import failed: "+ex.getMessage(),Toast.LENGTH_LONG).show());
            }
        }).start();
    }
    private void stopPlayback(){
        if(player!=null){try{player.stop();}catch(Exception ignored){}player.release();}
        player=null;playing=null;
    }
    @Override protected void onDestroy(){
        handler.removeCallbacks(refreshClock);stopPlayback();super.onDestroy();
    }

    private static final class WaveView extends View {
        private final Paint p=new Paint(3);
        private boolean active;
        WaveView(Context c){super(c);}
        void setActive(boolean v){if(active!=v){active=v;invalidate();}}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float w=getWidth(),h=getHeight();
            int bars=37;
            float spacing=w/(bars+0.4f);
            float now=SystemClock.uptimeMillis()/180.0f;
            float radius=Math.max(2,spacing*0.22f);
            for(int i=0;i<bars;i++){
                double env=Math.pow(Math.max(0,1-Math.abs(i-(bars-1)*0.5) / (bars*0.55)),1.4);
                double pulse=active ? 0.24+0.76*Math.abs(Math.sin(now*0.75+i*0.50))
                                    :0.30+0.50*Math.abs(Math.sin(i*.31));
                float amplitude=(float)(7+env*pulse*(h-10));
                float x=i*spacing+spacing/2;
                p.setColor(active ? 0xFF55EBC2 : (i%3==0?0xFF2C8D85:0xFF3DBFA3));
                canvas.drawRoundRect(x-radius,(h-amplitude)/2,x+radius,(h+amplitude)/2,
                        radius,radius,p);
            }
            if(active)postInvalidateDelayed(75);
        }
    }
}
