package com.heypilot.revanced;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import android.media.session.*;
import java.util.List;

public class MainActivity extends Activity {
 private TextView state, status;
 private static final String TARGET="app.revanced.android.youtube";
 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  LinearLayout col=new LinearLayout(this); col.setOrientation(1); col.setPadding(26,36,26,24); col.setBackgroundColor(0xff0b1020);
  ScrollView scroll=new ScrollView(this);scroll.addView(col);setContentView(scroll);
  TextView title=new TextView(this);title.setText("HEY PILOT");title.setTextSize(31);title.setTextColor(0xff6fcfff);col.addView(title);
  addText(col,"Voice commands for YouTube ReVanced only",18);
  state=addText(col,"Not listening",18);
  status=addText(col,"",15);
  addButton(col,"START HEY PILOT LISTENING",()->startListening());
  addButton(col,"STOP LISTENING",()->startService(new Intent(this,WakeService.class).setAction(WakeService.STOP)));
  addButton(col,"GRANT MEDIA CONTROL ACCESS",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
  addButton(col,"TEST PLAY: My name is Byf",()->send("play My name is Byf Destiny lore"));
  addButton(col,"TEST PAUSE",()->send("pause"));
  addButton(col,"TEST RESUME",()->send("resume"));
  addText(col,"Say: Hey Pilot, play My name is Byf. Or: Hey Pilot, pause. You must start the listener while this app is visible. Android's speech recognizer can time out, especially when locked. Speaker identity and fully automatic playback have not been verified. Test while parked.",14);
  update();
 }
 private TextView addText(LinearLayout c,String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffe0e9f5);t.setPadding(0,12,0,12);c.addView(t);return t;}
 private void addButton(LinearLayout c,String label,Runnable r){Button b=new Button(this);b.setText(label);c.addView(b);b.setOnClickListener(v->r.run());}
 private void startListening(){
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},11);status.setText("Grant microphone permission, then tap Start again.");return;}
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},12);status.setText("Grant notifications, then tap Start again.");return;}
  try{startForegroundService(new Intent(this,WakeService.class).setAction(WakeService.START));status.setText("Starting microphone foreground service");}catch(Exception ex){status.setText("Cannot start: "+ex.getMessage());}
 }
 private void send(String command){startService(new Intent(this,WakeService.class).setAction(WakeService.COMMAND).putExtra("command",command));}
 private void update(){
  try{getPackageManager().getPackageInfo(TARGET,0);status.setText("ReVanced detected. No official YouTube fallback.");}
  catch(PackageManager.NameNotFoundException ex){status.setText("ReVanced not found: "+TARGET);}
 }
 private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){state.setText(i.getStringExtra("message"));}};
 @Override protected void onResume(){super.onResume();IntentFilter f=new IntentFilter(WakeService.STATUS);if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,f);state.setText(getSharedPreferences("pilot",0).getString("last","Not listening"));}
 @Override protected void onPause(){try{unregisterReceiver(receiver);}catch(Exception ignored){}super.onPause();}
}