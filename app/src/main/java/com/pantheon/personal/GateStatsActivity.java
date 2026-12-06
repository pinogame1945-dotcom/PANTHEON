package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class GateStatsActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ZoneId zone=ZoneId.of("Asia/Tokyo");
    private LinearLayout results;
    private Spinner stores;
    private boolean destroyed;
    private int generation;
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff102c60);
        root.addView(PantheonHeader.create(this,"GATE · 混雑統計",0xfff7f8ff,this::finish,"更新",v->loadStores()),new LinearLayout.LayoutParams(-1,dp(56)));
        ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(12),dp(8),dp(12),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        stores=new Spinner(this);body.addView(stores);results=new LinearLayout(this);results.setOrientation(1);body.addView(results);
        setContentView(root);loadStores();
    }
    private TextView label(LinearLayout p,String s,int size){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xfff7f8ff);t.setPadding(0,dp(5),0,dp(5));p.addView(t);return t;
    }
    private void loadStores(){
        worker.execute(()->{
            List<String> names;try(GateHistory h=new GateHistory(this)){names=h.stores();}catch(Exception e){names=Collections.emptyList();}
            final List<String> values=names;runOnUiThread(()->{
                if(destroyed)return;results.removeAllViews();
                if(values.isEmpty()){label(results,"混雑履歴はまだありません。メイン画面の更新、または設定で定期取得を有効にしてください。",15);return;}
                ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values);stores.setAdapter(a);
                stores.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                    @Override public void onItemSelected(AdapterView<?> p,View v,int i,long id){load(values.get(i));}
                    @Override public void onNothingSelected(AdapterView<?> p){}
                });
            });
        });
    }
    private void load(String store){
        int token=++generation;long now=System.currentTimeMillis();results.removeAllViews();label(results,"集計中…",14);
        worker.execute(()->{
            List<GateHistory.Sample> rows;try(GateHistory h=new GateHistory(this)){rows=h.samples(store,now-30L*86400000L);}catch(Exception e){rows=Collections.emptyList();}
            final List<GateHistory.Sample> data=rows;runOnUiThread(()->{if(!destroyed&&token==generation)render(data,now);});
        });
    }
    private void render(List<GateHistory.Sample> data,long now){
        results.removeAllViews();label(results,"過去30日 · JST · 取得時刻基準",14);
        if(data.isEmpty()){label(results,"有効な人数データなし（欠測は0人扱いしません）",14);return;}
        long[][] sums=new long[7][24];int[][] counts=new int[7][24];int max=0,min=Integer.MAX_VALUE;
        ArrayList<GateHistory.Sample> day=new ArrayList<>();
        for(GateHistory.Sample s:data){
            ZonedDateTime z=Instant.ofEpochMilli(s.time).atZone(zone);int d=z.getDayOfWeek().getValue()-1,h=z.getHour();
            sums[d][h]+=s.count;counts[d][h]++;max=Math.max(max,s.count);min=Math.min(min,s.count);if(s.time>=now-86400000L)day.add(s);
        }
        label(results,"観測 "+data.size()+"件   最少 "+min+"人   最多 "+max+"人",17);
        label(results,"直近24時間",19);
        if(day.isEmpty())label(results,"観測なし",14);else results.addView(new Trend(day,now),new LinearLayout.LayoutParams(-1,dp(190)));
        label(results,"曜日 × 時間帯 ヒートマップ",19);
        label(results,"各セルは平均人数。灰色は欠測。色はこの店舗の観測範囲内の相対値。",12);
        results.addView(new Heat(sums,counts,max),new LinearLayout.LayoutParams(-1,dp(400)));
        label(results,"曜日別平均人数",19);
        String[] days={"月","火","水","木","金","土","日"};
        for(int d=0;d<7;d++){long sum=0;int n=0;for(int h=0;h<24;h++){sum+=sums[d][h];n+=counts[d][h];}label(results,days[d]+"曜   "+average(sum,n),14);}
        label(results,"時間帯別平均人数",19);
        for(int h=0;h<24;h++){long sum=0;int n=0;for(int d=0;d<7;d++){sum+=sums[d][h];n+=counts[d][h];}label(results,String.format(Locale.JAPAN,"%02d時   %s",h,average(sum,n)),14);}
        label(results,"空いている時間帯（3観測以上）",19);
        ArrayList<int[]> ranked=new ArrayList<>();
        for(int d=0;d<7;d++)for(int h=0;h<24;h++)if(counts[d][h]>=3)ranked.add(new int[]{d,h});
        ranked.sort(Comparator.comparingDouble(x->(double)sums[x[0]][x[1]]/counts[x[0]][x[1]]));
        if(ranked.isEmpty())label(results,"観測不足",14);
        else for(int i=0;i<Math.min(5,ranked.size());i++){int d=ranked.get(i)[0],h=ranked.get(i)[1];label(results,String.format(Locale.JAPAN,"%s曜 %02d時   %s",days[d],h,average(sums[d][h],counts[d][h])),14);}
        label(results,"過去の実測の平均であり、将来の混雑を保証するものではありません。",12);
    }
    private static String average(long sum,int n){return n==0?"—（欠測）":String.format(Locale.JAPAN,"%.1f人（%d件）",(double)sum/n,n);}
    private final class Trend extends View{
        final List<GateHistory.Sample> data;final long end;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Trend(List<GateHistory.Sample> d,long t){super(GateStatsActivity.this);data=d;end=t;setContentDescription("直近24時間の人数推移グラフ。欠測区間は結ばない。");}
        @Override protected void onDraw(Canvas c){
            c.drawColor(0xff1a3768);float left=dp(35),right=getWidth()-dp(10),top=dp(18),bottom=getHeight()-dp(24);if(right<=left)return;
            int max=1;for(GateHistory.Sample s:data)max=Math.max(max,s.count);
            p.setColor(0xffc6d2e7);p.setTextSize(dp(11));c.drawText(""+max,dp(4),top+dp(4),p);c.drawText("0",dp(4),bottom,p);c.drawText("24時間前",left,bottom+dp(16),p);c.drawText("現在",right-dp(25),bottom+dp(16),p);
            p.setColor(0xff41577c);c.drawLine(left,top,left,bottom,p);c.drawLine(left,bottom,right,bottom,p);
            p.setColor(0xff43c997);p.setStrokeWidth(dp(2));GateHistory.Sample previous=null;float px=0,py=0;
            for(GateHistory.Sample s:data){float x=left+(right-left)*(s.time-(end-86400000L))/86400000f,y=bottom-(bottom-top)*s.count/max;
                if(previous!=null&&s.time-previous.time<=30*60000L)c.drawLine(px,py,x,y,p);
                c.drawCircle(x,y,dp(3),p);previous=s;px=x;py=y;}
        }
    }
    private final class Heat extends View{
        final long[][] sums;final int[][] counts;final int max;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Heat(long[][] s,int[][] n,int m){super(GateStatsActivity.this);sums=s;counts=n;max=Math.max(1,m);setContentDescription("曜日と時間帯の平均人数ヒートマップ。欠測は灰色。");}
        @Override protected void onDraw(Canvas c){
            c.drawColor(0xff1a3768);float x0=dp(31),y0=dp(24),w=(getWidth()-x0-dp(6))/7f,h=(getHeight()-y0-dp(4))/24f;
            if(w<=0||h<=0)return;String[] day={"月","火","水","木","金","土","日"};p.setTextSize(dp(11));p.setTextAlign(Paint.Align.CENTER);p.setColor(0xfff7f8ff);
            for(int d=0;d<7;d++)c.drawText(day[d],x0+(d+.5f)*w,dp(16),p);
            for(int hour=0;hour<24;hour++){
                float y=y0+hour*h;p.setColor(0xffc6d2e7);c.drawText(String.format(Locale.JAPAN,"%02d",hour),dp(15),y+h*.8f,p);
                for(int d=0;d<7;d++){
                    int n=counts[d][hour];double avg=n==0?0:(double)sums[d][hour]/n;
                    int color=n==0?0xff41577c:Color.HSVToColor(new float[]{(float)(120*(1-Math.min(1,avg/max))),.65f,.85f});
                    float x=x0+d*w;p.setColor(color);c.drawRect(x+1,y+1,x+w-1,y+h-1,p);
                    if(n>0){p.setColor(0xff102030);c.drawText(String.format(Locale.JAPAN,"%.0f",avg),x+w/2,y+h*.8f,p);}
                }
            }
        }
    }
    @Override protected void onDestroy(){destroyed=true;generation++;worker.shutdownNow();super.onDestroy();}
}
