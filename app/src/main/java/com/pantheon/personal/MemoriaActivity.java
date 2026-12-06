package com.pantheon.personal;
import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class MemoriaActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private HomeUi ui;private EditText input;private Spinner source,range;
    private LinearLayout results;private TextView summary;
    private final int white=0xfff7f8ff,muted=0xffd2d9ec;
    private int base=0xff102c60,top=0xff4f5de7,limit=MemoriaSearch.PAGE,generation;
    private CancellationSignal searchCancel,detailCancel;
    private String activeQuery="";private int activeSource,activeRange;
    private boolean destroyed;
    private final String[] periods={"全期間","今日","7日","30日","1年"};
    private int dp(float n){return PantheonHeader.dp(this,n);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}
        ui=new HomeUi(this);LinearLayout root=ui.column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);
        ui.add(root,PantheonHeader.create(this,"MEMORIA",white,this::finish,null,null),56);
        LinearLayout controls=ui.column();controls.setPadding(dp(16),dp(4),dp(16),dp(8));ui.add(root,controls,-2);
        LinearLayout row=ui.row();
        input=new EditText(this);input.setSingleLine(true);input.setTextColor(white);input.setHintTextColor(muted);input.setTextSize(16);input.setHint("全記録を検索");
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        row.addView(input,new LinearLayout.LayoutParams(0,dp(52),1));
        row.addView(button("検索",()->startSearch(true)),new LinearLayout.LayoutParams(dp(68),dp(46)));ui.add(controls,row,-2);
        input.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEARCH||(e!=null&&e.getKeyCode()==KeyEvent.KEYCODE_ENTER&&e.getAction()==KeyEvent.ACTION_DOWN)){startSearch(true);return true;}return false;});
        LinearLayout selectors=ui.row();source=spinner(MemoriaSearch.LABELS);range=spinner(periods);
        selectors.addView(source,new LinearLayout.LayoutParams(0,dp(44),1));selectors.addView(range,new LinearLayout.LayoutParams(0,dp(44),1));ui.add(controls,selectors,-2);
        ui.add(controls,ui.txt("複数語はAND · -除外語 · \"語句\" · 全半角・大小文字・かなの違いを吸収",11,muted,false),-2);
        ui.space(controls,8);summary=ui.txt("検索語を入力してください。空欄で検索すると期間内の記録を表示します。",13,muted,false);ui.add(controls,summary,-2);
        ScrollView scroll=new ScrollView(this);results=ui.column();results.setPadding(dp(16),dp(4),dp(16),dp(24));scroll.addView(results);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.setFocusableInTouchMode(true);setContentView(root);root.requestFocus();
        if(b!=null){input.setText(b.getString("query",""));source.setSelection(b.getInt("source"));range.setSelection(b.getInt("range"));if(b.getBoolean("searched"))startSearch(true);}
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putString("query",input.getText().toString());b.putInt("source",source.getSelectedItemPosition());b.putInt("range",range.getSelectedItemPosition());b.putBoolean("searched",generation>0);super.onSaveInstanceState(b);}
    @Override protected void onDestroy(){destroyed=true;if(searchCancel!=null)searchCancel.cancel();if(detailCancel!=null)detailCancel.cancel();worker.shutdownNow();super.onDestroy();}
    private TextView button(String s,Runnable action){TextView v=ui.txt(s,14,white,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(8),dp(10),dp(8),dp(10));ui.clickable(v,0x25ffffff,12,action);return v;}
    private Spinner spinner(String[] items){
        Spinner v=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,items){
            @Override public View getView(int p,View convert,ViewGroup parent){TextView t=(TextView)super.getView(p,convert,parent);t.setTextColor(white);return t;}
        };a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);v.setAdapter(a);return v;
    }
    private long start(int index){
        LocalDate now=LocalDate.now();switch(index){case 1:return ChronosStore.startOf(now);case 2:return ChronosStore.startOf(now.minusDays(6));case 3:return ChronosStore.startOf(now.minusDays(29));case 4:return ChronosStore.startOf(now.minusYears(1));default:return 0;}
    }
    private void startSearch(boolean reset){
        if(reset){activeQuery=input.getText().toString();activeSource=source.getSelectedItemPosition();activeRange=range.getSelectedItemPosition();limit=MemoriaSearch.PAGE;}
        final MemoriaQuery q;
        try{q=MemoriaQuery.parse(activeQuery);}catch(IllegalArgumentException e){if(searchCancel!=null)searchCancel.cancel();generation++;results.removeAllViews();summary.setText(e.getMessage());return;}
        InputMethodManager keyboard=getSystemService(InputMethodManager.class);if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
        if(searchCancel!=null)searchCancel.cancel();
        CancellationSignal cancel=new CancellationSignal();searchCancel=cancel;int token=++generation;
        int s=activeSource,max=limit;long from=start(activeRange),to=System.currentTimeMillis()+1;
        summary.setText("検索中…");results.removeAllViews();
        worker.execute(()->{
            try{
                MemoriaSearch.Result r=new MemoriaSearch(this).search(q,s,from,to,max,cancel);
                runOnUiThread(()->{if(!destroyed&&token==generation&&!cancel.isCanceled())show(r);});
            }catch(android.os.OperationCanceledException ignored){}
            catch(RuntimeException e){Diagnostics.record(this,"memoria_search",e);runOnUiThread(()->{if(!destroyed&&token==generation)summary.setText("検索に失敗しました");});}
        });
    }
    private String date(long t){return new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",Locale.JAPAN).format(new Date(t));}
    private void show(MemoriaSearch.Result r){
        results.removeAllViews();summary.setText(r.total+"件 · 新しい順"+(r.errors.isEmpty()?"":" · 一部取得失敗"));
        if(!r.errors.isEmpty()){ui.add(results,ui.txt("取得できなかった情報源: "+String.join("、",r.errors),13,0xffffd0b8,false),-2);ui.space(results,8);}
        for(MemoriaSearch.Hit hit:r.hits){
            LinearLayout card=ui.card(results);
            ui.add(card,ui.txt(MemoriaSearch.LABELS[hit.kind]+"   ·   "+date(hit.time),12,0xffa5e8d3,true),-2);ui.space(card,5);
            ui.add(card,ui.txt(hit.title,16,white,true),-2);ui.space(card,5);ui.add(card,ui.txt(hit.preview,13,muted,false),-2);
            ui.clickable(card,0x25000000,24,()->detail(hit));
        }
        if(r.hits.isEmpty())ui.add(results,ui.txt("一致する記録なし",14,muted,false),-2);
        if(r.total>r.hits.size()&&limit<600)ui.add(results,button("さらに表示",()->{limit+=MemoriaSearch.PAGE;startSearch(false);}),-2);
        else if(r.total>r.hits.size())ui.add(results,ui.txt("表示は600件まで。期間や検索語を絞ってください。",12,muted,false),-2);
    }
    private void detail(MemoriaSearch.Hit hit){
        if(detailCancel!=null)detailCancel.cancel();
        CancellationSignal cancel=new CancellationSignal();detailCancel=cancel;
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=ui.column();root.setBackgroundColor(base);
        ui.add(root,PantheonHeader.create(this,MemoriaSearch.LABELS[hit.kind],white,d::dismiss,null,null),56);
        ScrollView scroll=new ScrollView(this);LinearLayout body=ui.column();body.setPadding(dp(20),dp(12),dp(20),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        ui.add(body,ui.txt(hit.title,21,white,true),-2);ui.space(body,8);ui.add(body,ui.txt(date(hit.time),12,muted,false),-2);ui.space(body,14);
        TextView text=ui.txt("原本を読み込み中…",15,white,false);text.setTextIsSelectable(true);ui.add(body,text,-2);
        d.setContentView(root);d.setOnDismissListener(x->cancel.cancel());d.show();if(d.getWindow()!=null){d.getWindow().setLayout(-1,-1);d.getWindow().setStatusBarColor(top);d.getWindow().setNavigationBarColor(base);}
        worker.execute(()->{
            String value;try{value=new MemoriaSearch(this).read(hit,cancel);}catch(android.os.OperationCanceledException e){return;}catch(RuntimeException e){Diagnostics.record(this,"memoria_detail",e);value=null;}
            final String data=value;runOnUiThread(()->{
                if(destroyed||cancel.isCanceled()||!d.isShowing())return;
                text.setText(data==null?"原本が削除されたか、読み込めませんでした。":data);
                if(data!=null){
                    ui.space(body,12);ui.add(body,button("原本のモジュールを開く",()->openSource(hit)), -2);
                }
            });
        });
    }
    private void openSource(MemoriaSearch.Hit h){
        Intent i;
        switch(h.kind){
            case 1:i=new Intent(this,NotificationActivity.class);break;
            case 2:case 3:i=new Intent(this,ClipboardActivity.class);i.putExtra("notes",h.kind==3);break;
            case 4:i=new Intent(this,NexusActivity.class);i.putExtra("memoria_project",h.aux);i.putExtra("memoria_thread",h.ref);break;
            case 5:i=new Intent(this,InboxActivity.class);i.putExtra("message_id",h.ref);i.putExtra("sender",h.aux);break;
            case 6:i=new Intent(this,InboxActivity.class);i.putExtra("routine_run",h.ref);break;
            case 7:i=new Intent(this,ChronosActivity.class);i.putExtra("memoria_day",Instant.ofEpochMilli(h.time).atZone(ZoneId.systemDefault()).toLocalDate().toString());break;
            case 8:i=new Intent(this,MimirActivity.class);i.putExtra("mimir_id",h.ref);break;
            default:return;
        }
        i.putExtra("dawn",getIntent().getBooleanExtra("dawn",false));startActivity(i);
    }
}
