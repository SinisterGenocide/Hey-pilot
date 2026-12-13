package com.heypilot.revanced;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.os.*;
import android.speech.*;
import java.util.*;

public class WakeService extends Service {
 static final String START="com.heypilot.revanced.START",STOP="com.heypilot.revanced.STOP",COMMAND="com.heypilot.revanced.COMMAND",STATUS="com.heypilot.revanced.STATUS";
 private static final String TARGET="app.revanced.android.youtube";
 private static final String MEDIA_SERVICE="com.google.android.apps.youtube.app.extensions.mediabrowser.impl.MainAppMediaBrowserService";
 private static final String PLAY_ACTIVITY="com.google.android.apps.youtube.app.application.Shell_MediaSearchActivity";
 private Handler main=new Handler(Looper.getMainLooper());
 private SpeechRecognizer recognizer;
 private MediaBrowser browser;
 private boolean listening=false,expecting=false;
 private long wakeTime=0;
 private int errors=0;
 private final Runnable retry=this::listen;
 @Override public IBinder onBind(Intent i){return null;}
 @Override public int onStartCommand(Intent i,int flags,int id){
  String action=i==null?START:i.getAction();
  if(STOP.equals(action)){shutdown("Stopped listening");return START_NOT_STICKY;}
  if(COMMAND.equals(action)){execute(i.getStringExtra("command"));return START_NOT_STICKY;}
  if(listening)return START_NOT_STICKY;
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!SpeechRecognizer.isRecognitionAvailable(this)){publish("Microphone or speech service unavailable");stopSelf();return START_NOT_STICKY;}
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("voice","Hey Pilot listening",NotificationManager.IMPORTANCE_LOW));
  Notification.Builder n=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"voice"):new Notification.Builder(this);
  n.setContentTitle("Hey Pilot").setContentText("Listening for Hey Pilot").setSmallIcon(android.R.drawable.ic_btn_speak_now).setOngoing(true).setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
  try{startForeground(2026,n.build());}catch(Exception e){publish("Foreground mic blocked: "+e.getClass().getSimpleName());stopSelf();return START_NOT_STICKY;}
  listening=true;setup();listen();publish("Listening for 'Hey Pilot' (experimental)");
  return START_NOT_STICKY;
 }
 private void setup(){
  recognizer=SpeechRecognizer.createSpeechRecognizer(this);
  recognizer.setRecognitionListener(new RecognitionListener(){
   @Override public void onReadyForSpeech(Bundle b){}
   @Override public void onBeginningOfSpeech(){}
   @Override public void onRmsChanged(float f){}
   @Override public void onBufferReceived(byte[] b){}
   @Override public void onEndOfSpeech(){}
   @Override public void onPartialResults(Bundle b){}
   @Override public void onEvent(int t,Bundle b){}
   @Override public void onResults(Bundle b){errors=0;ArrayList<String> list=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(list!=null&&!list.isEmpty())process(list.get(0));schedule(400);}
   @Override public void onError(int e){if(e!=SpeechRecognizer.ERROR_SPEECH_TIMEOUT&&e!=SpeechRecognizer.ERROR_NO_MATCH)errors++;if(errors>12)publish("Speech engine error "+e+"; retrying");schedule(Math.min(5000,500+errors*350));}
  });
 }
 private void listen(){
  if(!listening||recognizer==null)return;
  Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
  i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
  i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
  i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
  try{recognizer.startListening(i);}catch(Exception e){publish("Speech engine retry: "+e.getClass().getSimpleName());schedule(1600);}
 }
 private void schedule(int ms){main.removeCallbacks(retry);if(listening)main.postDelayed(retry,ms);}
 private void process(String s){
  String lower=s.toLowerCase(Locale.US);
  int pos=lower.indexOf("hey pilot");
  if(pos>=0){
   String cmd=s.substring(pos+9).replaceFirst("^[,.:;\\s]+","").trim();
   expecting=true;wakeTime=System.currentTimeMillis();
   if(!cmd.isEmpty()){expecting=false;execute(cmd);}else publish("Hey Pilot heard. Say a command.");
  }else if(expecting&&System.currentTimeMillis()-wakeTime<12000){expecting=false;execute(s);}
  else expecting=false;
 }
 private void execute(String s){
  if(s==null)return;String c=s.trim(),lower=c.toLowerCase(Locale.US);publish("Heard: "+c);
  if(lower.equals("stop listening")){shutdown("Voice listening stopped");return;}
  if(lower.equals("pause")||lower.equals("pause video")||lower.equals("stop video")){control("pause");return;}
  if(lower.equals("resume")||lower.equals("play")||lower.equals("continue")){control("play");return;}
  if(lower.equals("next")||lower.equals("skip")){control("next");return;}
  if(lower.startsWith("play ")){playSearch(c.substring(5));return;}
  if(lower.startsWith("find ")){playSearch(c.substring(5));return;}
  if(lower.startsWith("look for ")){playSearch(c.substring(9));return;}
  if(lower.startsWith("search for ")){playSearch(c.substring(11));return;}
  publish("Try: Hey Pilot, play My name is Byf");
 }
 private boolean installed(){try{getPackageManager().getPackageInfo(TARGET,0);return true;}catch(Exception e){return false;}}
 private void playSearch(String q){
  if(!installed()){publish("ReVanced not installed. No other player will open.");return;}
  if(browser!=null)try{browser.disconnect();}catch(Exception ignored){}
  try{
   browser=new MediaBrowser(this,new ComponentName(TARGET,MEDIA_SERVICE),new MediaBrowser.ConnectionCallback(){
    @Override public void onConnected(){try{new MediaController(WakeService.this,browser.getSessionToken()).getTransportControls().playFromSearch(q,Bundle.EMPTY);publish("Requested ReVanced play: "+q+". Verify playback.");}catch(Exception e){launchPlay(q);}}
    @Override public void onConnectionFailed(){launchPlay(q);}
   },null);
   browser.connect();
  }catch(Exception e){launchPlay(q);}
 }
 private void launchPlay(String q){
  Intent i=new Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH");
  i.setClassName(TARGET,PLAY_ACTIVITY);
  i.putExtra(android.app.SearchManager.QUERY,q);
  i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
  try{startActivity(i);publish("Opened search in ReVanced: "+q);}catch(Exception e){publish("ReVanced couldn't open while locked: "+e.getClass().getSimpleName());}
 }
 private void control(String verb){
  try{
   MediaSessionManager sm=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
   List<MediaController> sessions=sm.getActiveSessions(new ComponentName(this,MediaAccessService.class));
   for(MediaController c:sessions)if(TARGET.equals(c.getPackageName())){MediaController.TransportControls t=c.getTransportControls();if("pause".equals(verb))t.pause();else if("play".equals(verb))t.play();else t.skipToNext();publish("Sent "+verb+" to ReVanced");return;}
   publish("No ReVanced media session. Grant media access first.");
  }catch(Exception e){publish("Media access denied or unavailable");}
 }
 private void publish(String s){getSharedPreferences("pilot",0).edit().putString("last",s).apply();Intent i=new Intent(STATUS).setPackage(getPackageName()).putExtra("message",s);sendBroadcast(i);}
 private void shutdown(String s){listening=false;main.removeCallbacks(retry);if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}if(browser!=null){try{browser.disconnect();}catch(Exception ignored){}browser=null;}publish(s);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
 @Override public void onDestroy(){listening=false;main.removeCallbacks(retry);if(recognizer!=null)recognizer.destroy();if(browser!=null)try{browser.disconnect();}catch(Exception ignored){}super.onDestroy();}
}