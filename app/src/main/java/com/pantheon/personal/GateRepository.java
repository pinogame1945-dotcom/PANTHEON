package com.pantheon.personal;
import android.content.*;
import android.app.job.*;
import org.json.JSONObject;

/** Single-process serialized foreground/background access to the same encrypted session. */
final class GateRepository {
    private static final int JOB_ID=0x47415445;
    private static final String PREF="gate_collection";
    static final class Result{
        final JSONObject data;final String message,trace;final boolean saved;
        Result(JSONObject d,String m,String t,boolean s){data=d;message=m;trace=t;saved=s;}
    }
    static boolean saved(Context c){return new GateSessionStore(c).exists();}
    static boolean collecting(Context c){return c.getSharedPreferences(PREF,0).getBoolean("enabled",false);}
    static synchronized boolean setCollecting(Context c,boolean enabled){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(!enabled){c.getSharedPreferences(PREF,0).edit().putBoolean("enabled",false).commit();if(scheduler!=null)scheduler.cancel(JOB_ID);return true;}
        if(!saved(c)||scheduler==null)return false;
        JobInfo info=new JobInfo.Builder(JOB_ID,new ComponentName(c,GateCollectJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build();
        boolean ok=scheduler.schedule(info)==JobScheduler.RESULT_SUCCESS;
        c.getSharedPreferences(PREF,0).edit().putBoolean("enabled",ok).commit();return ok;
    }
    static synchronized Result login(Context c,String email,String password){
        return execute(c,email,password,false);
    }
    static synchronized Result refresh(Context c){return execute(c,null,null,false);}
    static synchronized Result collect(Context c){
        if(Thread.currentThread().isInterrupted()||!collecting(c))return new Result(null,"定期取得停止中","",saved(c));
        return execute(c,null,null,false);
    }
    static synchronized Result logout(Context c){return execute(c,null,null,true);}
    private static Result execute(Context c,String email,String password,boolean logout){
        GateSessionStore store=new GateSessionStore(c);FitPlaceClient client=new FitPlaceClient();
        JSONObject result=null;String message="取得完了";boolean restored=false;
        try{
            if(logout){
                try{client.restoreSession(store.load());client.resumeForLogout();client.logout();}
                finally{store.clear();setCollecting(c,false);}
                message="ログアウト完了";
            }else if(email!=null){
                // Replace the session only after a successful new login.
                result=client.loginAndFetch(email,password);
                store.save(client.exportSession());
            }else{
                JSONObject saved=store.load();if(saved==null){setCollecting(c,false);return new Result(null,"⋮ から混雑情報にログインしてください","",false);}
                client.restoreSession(saved);restored=true;
                result=client.resumeAndFetch();
                store.save(client.exportSession());
            }
            if(!store.exists())setCollecting(c,false);
            if(result!=null){
                try(GateHistory history=new GateHistory(c)){history.record(result);}
                catch(Exception e){message="取得完了（履歴保存失敗）";}
            }
        }catch(Exception e){
            message=e instanceof FitPlaceClient.Failure?e.getMessage():"接続・セッション保存処理に失敗しました";
            if(restored&&!client.hasSessionCookies()){store.clear();setCollecting(c,false);}
            if(logout){store.clear();setCollecting(c,false);message="端末のログイン情報を削除しました（サーバーログアウト未確認）";}
        }finally{client.close();}
        return new Result(result,message,client.diagnostics(),store.exists());
    }
}
