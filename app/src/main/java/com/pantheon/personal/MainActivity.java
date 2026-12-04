package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private final String[] names={"GORILLA","COLOSSEUM","ECLIPSE","KEIBA","メール","スケジュール","資産管理","メモ"};
    private final String[] descriptions={"トレーニング・身体管理","AI司令室・共同作業","セキュリティ情報","競馬・予測研究","受信箱・重要な連絡","予定・タスク","収支・固定費","知識・記録"};
    private final String[] icons={"G","C","E","K","✉","▦","¥","≡"};
    private final String[] numbers={"90 kg","3","12","8","2","3","¥128,400","5"};
    private final String[] labels={"ベンチプレス","参加AI","確認対象","注目レース","重要メール","今日の予定","今月の収支（例）","最近のメモ"};
    private final int[] accents={0xfff2b3a7,0xffe9cb9c,0xffa2caff,0xffa6e6c2,0xffc4cfff,0xffded0ff,0xfff8d4a0,0xffb8dfed};
    private boolean dawn=false;
    private int page=0, module=-1;
    private LinearLayout shell,body,nav;
    private ScrollView scroll;
    private int base(){return dawn?0xff343054:0xff102c60;}
    private int top(){return dawn?0xff7b80c8:0xff4f5de7;}
    private int middle(){return dawn?0xffc98ea7:0xff8d87e8;}
    private int white=0xfff7f8ff, muted=0xffd2d9ec;
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){super.onCreate(b); if(b!=null){dawn=b.getBoolean("dawn");page=b.getInt("page");module=b.getInt("module",-1);} render();}
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("dawn",dawn);b.putInt("page",page);b.putInt("module",module);}
    @Override public void onBackPressed(){if(module>=0){module=-1;render();}else if(page!=0){page=0;render();}else super.onBackPressed();}
    private GradientDrawable rounded(int color,float r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
    private void clickable(View v,int color,float radius,Runnable run){v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),rounded(color,radius),rounded(0xffffffff,radius)));v.setOnClickListener(w->run.run());v.setFocusable(true);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView txt(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("kern");t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    private void add(LinearLayout p,View v,int height){p.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    private void space(LinearLayout p,int h){add(p,new View(this),h);}
    private void weight(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private LinearLayout card(LinearLayout p){LinearLayout c=column();c.setPadding(dp(20),dp(18),dp(20),dp(18));c.setBackground(rounded(0x25000000,24));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);p.addView(c,lp);return c;}
    private void heading(LinearLayout p,String title,String sub){add(p,txt(title,22,white,true),-2);if(!sub.isEmpty()){space(p,5);add(p,txt(sub,13,muted,false),-2);}space(p,14);}
    private void render(){
        getWindow().setStatusBarColor(top());getWindow().setNavigationBarColor(base());getWindow().getDecorView().setSystemUiVisibility(0);
        shell=column();shell.setBackgroundColor(base());setContentView(shell);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column();scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        FrameLayout hero=new FrameLayout(this);int h=module>=0?275:page==0?345:220;add(content,hero,h);
        hero.addView(new Landscape(this),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout header=column();header.setPadding(dp(24),dp(24),dp(24),dp(18));hero.addView(header,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout bar=row();TextView title=txt(module>=0?"‹  PANTHEON":"PANTHEON",18,white,true);title.setLetterSpacing(.10f);weight(bar,title);
        if(module>=0){title.setOnClickListener(v->{module=-1;render();});title.setContentDescription("戻る");}
        TextView theme=txt(dawn?"☀":"☾",26,white,false);theme.setGravity(Gravity.CENTER);bar.addView(theme,new LinearLayout.LayoutParams(dp(48),dp(48)));clickable(theme,0x14000000,24,()->{dawn=!dawn;render();});theme.setContentDescription("配色を切り替え");
        add(header,bar,48);space(header,24);
        if(module>=0){add(header,txt(descriptions[module],15,white,false),-2);space(header,10);add(header,txt(numbers[module],module==6?46:64,white,false),-2);space(header,10);add(header,txt(labels[module],17,white,true),-2);}
        else if(page==0){add(header,txt("12月4日  金曜日",16,white,true),-2);space(header,8);add(header,txt("16:21",76,white,false),-2);space(header,5);add(header,txt("今日のハイライト",20,white,true),-2);}
        else {add(header,txt("すべての機能",34,white,true),-2);space(header,8);add(header,txt("ひとつの場所に、必要なものを。",15,white,false),-2);}
        body=column();body.setPadding(dp(16),0,dp(16),dp(18));add(content,body,-2);
        if(module>=0)detail();else if(page==0)home();else modules();
        navigation();
    }
    private void open(int i){module=i;render();}
    private void home(){
        LinearLayout c=card(body);heading(c,"今日の概要","デザイン確認用 · サンプル");
        LinearLayout stats=row();stat(stats,"16°","晴れ");stat(stats,"3","予定");stat(stats,"2","重要メール");add(c,stats,-2);
        space(body,8);heading(body,"今日の予定","");
        LinearLayout schedule=card(body);line(schedule,"18:30","トレーニング","胸・三頭");space(schedule,14);line(schedule,"20:00","夕食","プライベート");space(schedule,14);line(schedule,"22:00","開発・研究","PANTHEON");clickable(schedule,0x25000000,24,()->open(5));
        space(body,8);heading(body,"マイモジュール","");for(int i=0;i<4;i++)moduleCard(body,i);
        TextView more=txt("すべての機能を見る  ›",15,white,true);more.setGravity(Gravity.CENTER);add(body,more,52);clickable(more,0x16000000,20,()->{page=1;render();});
    }
    private void stat(LinearLayout parent,String number,String label){LinearLayout c=column();add(c,txt(number,29,white,true),-2);space(c,5);add(c,txt(label,12,muted,false),-2);weight(parent,c);}
    private void line(LinearLayout p,String time,String name,String sub){LinearLayout r=row();TextView t=txt(time,15,muted,true);r.addView(t,new LinearLayout.LayoutParams(dp(65),-2));LinearLayout x=column();add(x,txt(name,17,white,true),-2);space(x,5);add(x,txt(sub,13,muted,false),-2);weight(r,x);add(p,r,-2);}
    private void modules(){heading(body,"マイモジュール","");for(int i=0;i<names.length;i++)moduleCard(body,i);}
    private void moduleCard(LinearLayout parent,int i){LinearLayout c=card(parent),r=row();TextView icon=txt(icons[i],22,accents[i],true);icon.setGravity(Gravity.CENTER);icon.setBackground(rounded(0x18ffffff,16));r.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout words=column();words.setPadding(dp(14),0,dp(4),0);add(words,txt(names[i],18,white,true),-2);space(words,5);add(words,txt(descriptions[i],12,muted,false),-2);weight(r,words);TextView arrow=txt("›",27,muted,false);r.addView(arrow);add(c,r,-2);clickable(c,0x25000000,24,()->open(i));}
    private void detail(){
        heading(body,"概要","サンプル画面 · 実データ未接続");
        LinearLayout c=card(body);
        if(module==0){heading(c,"トレーニング推移","直近6回 · デモ");add(c,new Graph(this,accents[module]),115);space(c,10);line(c,"今日","胸・三頭","ベンチプレス／ダンベル");}
        else if(module==1){line(c,"AI 01","ChatGPT","待機中");space(c,15);line(c,"AI 02","モガドール","待機中");space(c,15);line(c,"AI 03","Claude","待機中");}
        else if(module==2){line(c,"重要","脆弱性の確認","未確認 2件");space(c,15);line(c,"通常","週間レポート","確認対象 10件");}
        else if(module==3){line(c,"研究","モデルの予測結果","サンプルレース");space(c,15);line(c,"分析","期待値・検証","実データ未接続");}
        else if(module==4){line(c,"重要","確認が必要なメール","デモメッセージ");space(c,15);line(c,"通常","受信トレイ","サンプル 2件");}
        else if(module==5){line(c,"18:30","トレーニング","予定");space(c,15);line(c,"20:00","夕食","予定");space(c,15);line(c,"22:00","開発・研究","予定");}
        else if(module==6){heading(c,"月間推移","サンプル");add(c,new Graph(this,accents[module]),115);space(c,10);line(c,"収入","¥280,000","例");space(c,12);line(c,"支出","¥151,600","例");}
        else{line(c,"01","開発アイデア","サンプルメモ");space(c,15);line(c,"02","調査ノート","サンプルメモ");}
        TextView back=txt("‹  モジュール一覧へ",15,white,true);back.setGravity(Gravity.CENTER);add(body,back,52);clickable(back,0x19000000,20,()->{module=-1;page=1;render();});
    }
    private void navigation(){nav=row();nav.setPadding(dp(12),dp(5),dp(12),dp(7));nav.setBackgroundColor(base());add(shell,nav,66);tab("⌂","ホーム",0);tab("▦","機能一覧",1);}
    private void tab(String icon,String name,int index){LinearLayout box=column();box.setGravity(Gravity.CENTER);TextView a=txt(icon,24,page==index&&module<0?white:muted,true);a.setGravity(Gravity.CENTER);add(box,a,-2);space(box,3);TextView b=txt(name,12,page==index&&module<0?white:muted,page==index&&module<0);b.setGravity(Gravity.CENTER);add(box,b,-2);nav.addView(box,new LinearLayout.LayoutParams(0,-1,1));clickable(box,page==index&&module<0?0x18000000:0x00000000,20,()->{page=index;module=-1;render();});}
    private class Graph extends View{
        Paint p=new Paint(3);int accent;Graph(Context c,int color){super(c);accent=color;}
        protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),pad=dp(8);p.setColor(0x26ffffff);p.setStrokeWidth(dp(1));for(int i=1;i<=3;i++)c.drawLine(pad,h*i/4,w-pad,h*i/4,p);float[] values={.72f,.62f,.68f,.45f,.34f,.22f};Path path=new Path();p.setColor(accent);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);for(int i=0;i<values.length;i++){float x=pad+(w-2*pad)*i/(values.length-1),y=h*values[i];if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}c.drawPath(path,p);p.setStyle(Paint.Style.FILL);for(int i=0;i<values.length;i++)c.drawCircle(pad+(w-2*pad)*i/(values.length-1),h*values[i],dp(3),p);}
    }
    private class Landscape extends View{
        Paint p=new Paint(3);Landscape(Context c){super(c);}
        void fill(Canvas c,int col,float... xy){p.setShader(null);p.setColor(col);Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();c.drawPath(path,p);}
        protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();
            p.setShader(new LinearGradient(0,0,0,h,new int[]{top(),middle(),base()},new float[]{0,.64f,1},Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);
            float sx=w*.79f,sy=h*.58f,r=w*.20f;
            p.setShader(new RadialGradient(sx,sy,r,new int[]{0x99fff5cf,0x38ffddc8,0x00ffddc8},new float[]{0,.28f,1},Shader.TileMode.CLAMP));c.drawCircle(sx,sy,r,p);p.setShader(null);p.setColor(0xfff8e6c5);c.drawCircle(sx,sy,w*.047f,p);
            fill(c,dawn?0xff67617f:0xff485995,0,h*.78f,w*.12f,h*.72f,w*.25f,h*.76f,w*.42f,h*.67f,w*.55f,h*.74f,w*.72f,h*.69f,w*.91f,h*.75f,w,h*.70f,w,h,0,h);
            fill(c,dawn?0xff454263:0xff2a427a,0,h*.84f,w*.18f,h*.80f,w*.35f,h*.83f,w*.50f,h*.78f,w*.69f,h*.82f,w*.89f,h*.77f,w,h*.80f,w,h,0,h);
            // A small, original temple silhouette at the horizon, not a Samsung asset.
            float x=w*.77f,y=h*.80f,t=w*.16f,k=t*.56f;
            fill(c,dawn?0xff38354f:0xff21396d,x-t*.5f,y-k,x,y-k-t*.22f,x+t*.5f,y-k,x+t*.5f,y-k+t*.06f,x-t*.5f,y-k+t*.06f);
            p.setColor(dawn?0xff38354f:0xff21396d);for(int i=0;i<4;i++)c.drawRect(x-t*.38f+i*t*.23f,y-k+t*.08f,x-t*.30f+i*t*.23f,y,p);c.drawRect(x-t*.52f,y,x+t*.52f,y+t*.06f,p);
            p.setShader(new LinearGradient(0,h*.77f,0,h,new int[]{base()&0x00ffffff,base()},null,Shader.TileMode.CLAMP));c.drawRect(0,h*.77f,w,h,p);p.setShader(null);
        }
    }
}
