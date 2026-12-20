package com.pantheon.personal;

import android.content.*;
import android.os.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import org.json.*;

/** One durable foreground request per lane. Never create a new ID on a retry. */
final class MogadorLink {
    private static final ExecutorService IO=Executors.newFixedThreadPool(3);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final NexusCredentials credentials;
    private final BiConsumer<String,String> emit;
    private boolean visible;
    private final Lane chat=new Lane("chat"), state=new Lane("state"), notice=new Lane("notice"), speech=new Lane("speech");
    MogadorLink(Context c,BiConsumer<String,String> emit){
        this.emit=emit;
        prefs=c.getSharedPreferences("mogador",0);
        credentials=new NexusCredentials(c);
    }
    void resume(){visible=true;chat.poll();state.poll();notice.poll();speech.poll();}
    void pause(){visible=false;}
    void ask(String actor,String question,String context){
        if(!actor.equals("muse")&&!actor.equals("chatgpt"))return;
        if(question.trim().isEmpty()||question.length()>500)return;
        chat.begin(actor,"PANTHEON 音声端末。回答は日本語120文字以内。外部送信や購入は確認を取る。回答はこのジョブに返し、SSHや端末ファイルを使わない。直近の会話（参考）\n"+
            context.substring(Math.max(0,context.length()-1600))+"\n今回の発話："+question);
    }
    void notice(String prompt){
        if(prompt.trim().isEmpty()||prompt.length()>2000)return;
        if(!prefs.getString("pending_notice","").isEmpty()){notice.poll();return;}
        notice.begin("muse","PANTHEON お知らせ欄の更新。読み取りのみ。外部への送信や変更は禁止。回答は表示用の日本語本文のみ、8000文字以内。取得できない情報は明示する。\n"+prompt);
    }
    void periodicSpeech(String prompt){
        if(prompt.trim().isEmpty()||prompt.length()>2000)return;
        if(!prefs.getString("pending_speech","").isEmpty()){speech.poll();return;}
        speech.begin("muse","PANTHEON モガドール定期発話。読み取りのみ。外部送信や変更は禁止。話しかける内容を日本語500文字以内の本文で返す。話すことがなければ NO_SPEECH のみ返す。\n"+prompt);
    }
    void refresh(String month){
        if(!month.matches("[0-9]{4}-[0-9]{2}"))return;
        state.begin("muse","PANTHEON表示更新。読み取りのみ。SSH不要。"+month+"の両アカウントの予定を重複除去し、noticeは空文字にして。回答はJSONだけ。形式 {\"month\":\""+month+"\",\"notice\":\"お知らせ\",\"events\":[{\"d\":\"YYYY-MM-DD\",\"t\":\"HH:mmまたは空文字\",\"s\":\"予定名\"}]}。取得不能時はエラーを返し、予定を創作しない。");
    }
    private final class Lane {
        final String key;
        boolean running;
        int errors,attempts;
        Lane(String key){this.key="pending_"+key;}
        void begin(String actor,String prompt){
            if(!credentials.ready(actor)){emit.accept("error","NEXUS で "+NexusConversation.label(actor)+" の認証を設定してください");return;}
            try{
                JSONObject req=new JSONObject().put("actor",actor).put("prompt",prompt)
                    .put("id","android-"+UUID.randomUUID()).put("time",System.currentTimeMillis());
                prefs.edit().putString(key,req.toString()).apply();
                errors=attempts=0;
                poll();
            }catch(Exception e){emit.accept("error","依頼を保存できません");}
        }
        void poll(){
            String raw=prefs.getString(key,"");
            if(!visible||running||raw.isEmpty())return;
            running=true;
            IO.execute(()->{
                String answer=null,updated=raw,error=null,actor="";
                boolean terminal=false;
                try{
                    JSONObject r=new JSONObject(raw);
                    actor=r.getString("actor");
                    if(System.currentTimeMillis()-r.getLong("time")>900000){
                        terminal=true;error="応答待ち期限を超えました";
                    }else{
                        NexusClient client=new NexusClient(credentials.loadFor(actor),actor);
                        NexusClient.Job job=r.has("job")?client.get(r.getString("job")):client.create(r.getString("id"),r.getString("prompt"));
                        if(!job.requestId.equals(r.getString("id"))||!job.prompt.equals(r.getString("prompt")))throw new java.io.IOException();
                        updated=r.put("job",job.id).toString();
                        answer=job.answer;
                        if(!"completed".equals(job.status))answer=null;
                    }
                }catch(Exception e){
                    error=NexusClient.errorMessage(e);
                    if(e instanceof NexusClient.ApiException){
                        int http=((NexusClient.ApiException)e).http;
                        terminal=http>=400&&http<500&&http!=429;
                    }
                }
                String result=answer,next=updated,err=error,who=actor;
                boolean fatal=terminal;
                ui.post(()->{
                    running=false;
                    if(!visible)return;
                    if(!raw.equals(prefs.getString(key,""))){poll();return;}
                    if(result!=null||fatal||(err!=null&&++errors>=4)){
                        prefs.edit().remove(key).apply();
                        if(err!=null)emit.accept("error",err+"。処理状況を確認してください");
                        else emit.accept(this==chat?"reply_"+who:this==notice?"notice_result":this==speech?"speech_result":"snapshot",result);
                    }else{
                        if(err==null)errors=0;
                        prefs.edit().putString(key,next).apply();
                        ui.postDelayed(this::poll,err!=null?8000:++attempts<12?2000:8000);
                    }
                });
            });
        }
    }
}
