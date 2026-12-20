package com.pantheon.personal;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.speech.tts.*;
import java.util.Locale;
import java.util.function.BiConsumer;

final class MogadorVoice {
    static final int MIC=716;
    private final Activity host;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final BiConsumer<String,String> send;
    private final TextToSpeech tts;
    private SpeechRecognizer engine;
    private boolean visible, repeat, once, asking, ready, talking, closed;
    private int failures, seq;
    private final Runnable retry=this::listen;
    private final Runnable watchdog=()->failure(SpeechRecognizer.ERROR_SPEECH_TIMEOUT);

    MogadorVoice(Activity a,BiConsumer<String,String> events){
        host=a;
        send=events;
        tts=new TextToSpeech(a,status->main.post(()->init(status)));
    }
    private void init(int status){
        if(closed||status!=TextToSpeech.SUCCESS)return;
        ready=tts.setLanguage(Locale.JAPANESE)>=0;
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            public void onStart(String id){}
            public void onDone(String id){finish(id,false);}
            public void onError(String id){finish(id,true);}
        });
    }
    void resume(){visible=true; schedule(350);}
    void pause(){
        visible=false;
        if(!asking)once=false;
        silence();
    }
    private void silence(){
        release();
        seq++;
        talking=false;
        tts.stop();
        send.accept("voice","idle");
    }
    void close(){closed=true;pause();tts.shutdown();}
    void stop(){repeat=once=false;silence();send.accept("repeat","off");}
    void start(boolean continuous){
        if(!visible||asking)return;
        if(continuous)repeat=true;
        else once=true;
        failures=0;
        silence();
        listen();
    }
    void permission(boolean allowed){
        asking=false;
        if(!allowed){stop();send.accept("error","マイクが許可されていません");}
        else schedule(300);
    }
    private void release(){
        main.removeCallbacks(retry);
        main.removeCallbacks(watchdog);
        SpeechRecognizer old=engine;
        engine=null;
        if(old!=null)old.destroy();
    }
    private void schedule(int delay){
        main.removeCallbacks(retry);
        if(visible&&!talking&&(once||repeat))main.postDelayed(retry,delay);
    }
    private void failure(int code){
        if(engine==null)return;
        release();
        once=false;
        send.accept("voice","idle");
        boolean quiet=code==6||code==7;
        if(!quiet)failures++;
        if(code==9||failures>=4)stop();
        else schedule(quiet?600:3000*failures);
        if(!quiet||!repeat)send.accept("error",quiet?"聞き取れませんでした":"音声認識エラー "+code);
    }
    private void listen(){
        if(!visible||talking||asking||engine!=null||!(once||repeat))return;
        if(host.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            asking=true;
            host.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},MIC);
            return;
        }
        try{
            if(!SpeechRecognizer.isRecognitionAvailable(host))throw new IllegalStateException();
            SpeechRecognizer current=SpeechRecognizer.createSpeechRecognizer(host);
            engine=current;
            current.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(engine==current)send.accept("voice","listening");}
                public void onResults(Bundle b){
                    if(engine!=current)return;
                    release();once=false;failures=0;
                    send.accept("voice","idle");
                    java.util.List<String> results=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(results!=null&&!results.isEmpty())send.accept("heard",results.get(0));
                    schedule(600);
                }
                public void onError(int e){if(engine==current)failure(e);}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int n,Bundle b){}
            });
            main.postDelayed(watchdog,30000);
            current.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ja-JP"));
        }catch(RuntimeException ex){stop();send.accept("error","音声認識サービスを確認してください");}
    }
    void speak(String text){
        if(!visible||text.isEmpty())return;
        if(!ready){send.accept("error","日本語の読み上げを利用できません");return;}
        release();talking=true;once=false;
        String id=String.valueOf(++seq);
        send.accept("voice","speaking");
        if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id)==TextToSpeech.ERROR)finish(id,true);
        main.postDelayed(()->finish(id,true),90000);
    }
    private void finish(String id,boolean failed){
        main.post(()->{
            if(closed||!talking||!String.valueOf(seq).equals(id))return;
            if(failed)tts.stop();
            talking=false;send.accept("voice","idle");schedule(750);
            if(failed)send.accept("error","読み上げに失敗しました");
        });
    }
}
