package com.heypilot.revanced;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.os.*;
import java.util.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.SpeechService;
import org.vosk.android.RecognitionListener;
import org.vosk.android.StorageService;

public class WakeService extends Service {
 static final String START="com.heypilot.revanced.START", STOP="com.heypilot.revanced.STOP", COMMAND="com.heypilot.revanced.COMMAND", STATUS="com.heypilot.revanced.STATUS";
 private static final String TARGET="app.revanced.android.youtube";
 private static final String MEDIA_SERVICE="com.google.android.apps.youtube.app.extensions.mediabrowser.impl.MainAppMediaBrowserService";
 private static final String PLAY_ACTIVITY="com.google.android.apps.youtube.app.application.Shell_MediaSearchActivity";
 private SpeechService speech;
 private Recognizer decoder;
 private Model model;
 private MediaBrowser browser;
 private volatile boolean listening=false, expecting=false, loading=false;
 private long wakeTime=0, lastCommand=0;
 private String lastPhrase="";
 @Override public IBinder onBind(Intent i){return null;}
 @Override public int onStartCommand(Intent intent, int flags,int startId){
  String action=intent==null?START:intent.getAction();
  if(STOP.equals(action)){shutdown("Stopped listening");return START_NOT_STICKY;}
  if(COMMAND.equals(action)){execute(intent.getStringExtra("command"));return START_NOT_STICKY;}
  if(listening||loading)return START_NOT_STICKY;
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){publish("Allow microphone permission first");stopSelf();return START_NOT_STICKY;}
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  nm.createNotificationChannel(new NotificationChannel("voice","Hey Pilot voice service",NotificationManager.IMPORTANCE_LOW));
  Notification notification=new Notification.Builder(this,"voice")
    .setContentTitle("Hey Pilot: voice listening")
    .setContentText("On-device voice recognition active; tap to open")
    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
    .setOngoing(true)
    .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
    .build();
  try{startForeground(2026, notification);}catch(Exception e){publish("Microphone start blocked: "+e.getClass().getSimpleName());stopSelf();return START_NOT_STICKY;}
  loading=true; publish("Loading offline voice model (first use may be slower)");
  StorageService.unpack(this,"model-en-us","pilot-model", unpacked->{
    if(!loading)return;
    try{
      model=unpacked;
      decoder=new Recognizer(model,16000f);
      speech=new SpeechService(decoder,16000f);
      listening=speech.startListening(new RecognitionListener(){
        @Override public void onPartialResult(String data){handle(data,true);}
        @Override public void onResult(String data){handle(data,false);}
        @Override public void onFinalResult(String data){handle(data,false);}
        @Override public void onError(Exception e){publish("Offline microphone error: "+e.getMessage());}
        @Override public void onTimeout(){publish("Microphone listening timed out");}
      });
      loading=false;
      publish(listening?"Listening continuously for Hey Pilot":"Could not start offline microphone");
    }catch(Exception e){loading=false;publish("Offline voice startup failed: "+e.getMessage());stopSelf();}
  }, e->{loading=false;publish("Voice model failed: "+e.getMessage());stopSelf();});
  return START_NOT_STICKY;
 }
 private synchronized void handle(String json, boolean partial){
  if(!listening)return;
  String message="";
  try{JSONObject v=new JSONObject(json);message=v.optString(partial?"partial":"text","").trim();}catch(Exception ignored){}
  if(message.isEmpty())return;
  String lower=message.toLowerCase(Locale.US);
  long now=System.currentTimeMillis();
  if(expecting&&now-wakeTime>12000)expecting=false;
  // A partial wake word merely arms the command receiver. Only completed phrases run commands.
  if(lower.contains("hey pilot")){
    expecting=true;wakeTime=now;
    if(!partial){
      int p=lower.indexOf("hey pilot");
      String command=message.substring(p+9).trim();
      if(!command.isEmpty()){expecting=false;runOnce(command,now);}
      else publish("Hey Pilot heard. Say your command.");
    }
    return;
  }
  if(!partial&&expecting&&now-wakeTime<12000){expecting=false;runOnce(message,now);}
 }
 private void runOnce(String cmd,long now){
  if(cmd.toLowerCase(Locale.US).equals(lastPhrase)&&now-lastCommand<3500)return;
  lastPhrase=cmd.toLowerCase(Locale.US);lastCommand=now;
  execute(cmd);
 }
 private void execute(String input){
  if(input==null)return;
  String command=input.trim();
  String s=command.toLowerCase(Locale.US);
  publish("Heard: "+command);
  if(s.equals("stop listening")){shutdown("Voice listening stopped");return;}
  if(s.equals("pause")||s.equals("pause video")||s.equals("stop video")){control("pause");return;}
  if(s.equals("resume")||s.equals("play")||s.equals("continue")){control("play");return;}
  if(s.equals("next")||s.equals("skip")||s.equals("skip video")){control("next");return;}
  if(s.startsWith("play ")){playSearch(command.substring(5));return;}
  if(s.startsWith("find ")){playSearch(command.substring(5));return;}
  if(s.startsWith("look for ")){playSearch(command.substring(9));return;}
  if(s.startsWith("search for ")){playSearch(command.substring(11));return;}
  publish("Try: Hey Pilot, play My name is Byf");
 }
 private boolean installed(){try{getPackageManager().getPackageInfo(TARGET,0);return true;}catch(Exception ignored){return false;}}
 private void playSearch(String q){
  if(!installed()){publish("ReVanced not installed. No other player will open.");return;}
  if(browser!=null)try{browser.disconnect();}catch(Exception ignored){}
  try{
   browser=new MediaBrowser(this,new ComponentName(TARGET,MEDIA_SERVICE),new MediaBrowser.ConnectionCallback(){
    @Override public void onConnected(){
      try{new MediaController(WakeService.this,browser.getSessionToken()).getTransportControls().playFromSearch(q,Bundle.EMPTY);publish("Sent play search to ReVanced: "+q);}
      catch(Exception ex){launchPlay(q);}
    }
    @Override public void onConnectionFailed(){launchPlay(q);}
   },null);
   browser.connect();
  }catch(Exception e){launchPlay(q);}
 }
 private void launchPlay(String q){
  Intent i=new Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").setClassName(TARGET,PLAY_ACTIVITY);
  i.putExtra(android.app.SearchManager.QUERY,q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
  try{startActivity(i);publish("Opened ReVanced search: "+q);}
  catch(Exception e){publish("ReVanced couldn't open while locked: "+e.getClass().getSimpleName());}
 }
 private void control(String verb){
  try{
   MediaSessionManager manager=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
   List<MediaController> sessions=manager.getActiveSessions(new ComponentName(this,MediaAccessService.class));
   for(MediaController c:sessions)if(TARGET.equals(c.getPackageName())){
     MediaController.TransportControls t=c.getTransportControls();
     if("pause".equals(verb))t.pause();else if("play".equals(verb))t.play();else t.skipToNext();
     publish("Sent "+verb+" to ReVanced");return;
   }
   publish("No active ReVanced media session; start a video first");
  }catch(Exception e){publish("Media access unavailable: "+e.getClass().getSimpleName());}
 }
 private void publish(String state){
  getSharedPreferences("pilot",0).edit().putString("last",state).apply();
  sendBroadcast(new Intent(STATUS).setPackage(getPackageName()).putExtra("message",state));
 }
 private void shutdown(String state){
  listening=false;loading=false;
  if(speech!=null){speech.stop();speech.shutdown();speech=null;}
  if(decoder!=null){decoder.close();decoder=null;}
  if(model!=null){model.close();model=null;}
  if(browser!=null){try{browser.disconnect();}catch(Exception ignored){}browser=null;}
  publish(state);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
 }
 @Override public void onDestroy(){
  listening=false;loading=false;
  if(speech!=null){speech.stop();speech.shutdown();speech=null;}
  if(decoder!=null){decoder.close();decoder=null;}
  if(model!=null){model.close();model=null;}
  if(browser!=null)try{browser.disconnect();}catch(Exception ignored){}
  super.onDestroy();
 }
}