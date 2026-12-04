package com.pantheon.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public final class ClipboardActivity extends Activity {
    private int base=0xff102c60, top=0xff4f5de7;
    private final int white=0xfff7f8ff, muted=0xffd2d9ec;
    private ClipboardStore store;
    private ClipboardManager clipboard;
    private ClipboardManager.OnPrimaryClipChangedListener listener;
    private ListView list;
    private EditText search;
    private TextView count, all, favorites, empty, more;
    private boolean pinnedOnly=false;
    private int limit=100;
    private String query="";
    private android.widget.PopupWindow activeMenu;
    private final ArrayList<ClipboardStore.Entry> items=new ArrayList<>();
    private BaseAdapter adapter;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int r){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(r));return d;}
    private void press(View v,int color,int r,Runnable action){v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(color,r),shape(0xffffffff,r)));v.setOnClickListener(w->action.run());v.setFocusable(true);}
    private TextView text(String value,float sp,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private LinearLayout col(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.VERTICAL);return x;}
    private LinearLayout row(){LinearLayout x=new LinearLayout(this);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
    private void add(LinearLayout p,View v,int h){p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    private void gap(LinearLayout p,int h){add(p,new View(this),h);}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);if(getIntent().getBooleanExtra("dawn",false)){base=0xff343054;top=0xff7b80c8;}store=ClipboardStore.get(this);clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);build();if(saved==null)handleShare(getIntent());else{pinnedOnly=saved.getBoolean("pinned");query=saved.getString("query","");search.setText(query);reload();}}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleShare(i);}
    @Override protected void onSaveInstanceState(Bundle b){b.putBoolean("pinned",pinnedOnly);b.putString("query",query);super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();listener=()->{if(hasWindowFocus()&&store.capture(this))reload();};clipboard.addPrimaryClipChangedListener(listener);}
    @Override protected void onPause(){if(listener!=null){clipboard.removePrimaryClipChangedListener(listener);listener=null;}super.onPause();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus&&store!=null){getWindow().getDecorView().postDelayed(()->{if(hasWindowFocus()&&!isFinishing()&&store.capture(this))reload();},150);}}
    @Override protected void onDestroy(){if(activeMenu!=null)activeMenu.dismiss();super.onDestroy();}
    private void handleShare(Intent i){if(Intent.ACTION_SEND.equals(i.getAction())&&"text/plain".equals(i.getType())){CharSequence t=i.getCharSequenceExtra(Intent.EXTRA_TEXT);if(t!=null&&t.length()>0){store.save(t.toString());pinnedOnly=false;query="";search.setText("");reload();Toast.makeText(this,"履歴に保存しました",Toast.LENGTH_SHORT).show();}}}
    private void build(){
        getWindow().setStatusBarColor(top);getWindow().setNavigationBarColor(base);getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root=col();root.setBackgroundColor(base);root.setFocusableInTouchMode(true);setContentView(root);
        LinearLayout header=col();header.setPadding(dp(24),dp(16),dp(24),dp(18));header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));add(root,header,-2);
        LinearLayout bar=row();TextView back=text("‹",32,white,false);back.setGravity(Gravity.CENTER);bar.addView(back,new LinearLayout.LayoutParams(dp(44),dp(44)));press(back,0x14000000,22,this::finish);back.setContentDescription("戻る");
        TextView title=text("クリップボード",21,white,true);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView menu=text("⋮",28,white,true);menu.setGravity(Gravity.CENTER);bar.addView(menu,new LinearLayout.LayoutParams(dp(44),dp(44)));press(menu,0x14000000,22,()->mainMenu(menu));menu.setContentDescription("クリップボードの操作");add(header,bar,44);
        gap(header,15);count=text("0 件",43,white,false);add(header,count,-2);gap(header,6);add(header,text("コピーした言葉を、いつでも。",14,muted,false),-2);
        LinearLayout controls=col();controls.setPadding(dp(16),0,dp(16),dp(10));add(root,controls,-2);
        search=new EditText(this);search.setSingleLine(true);search.setTextSize(15);search.setTextColor(white);search.setHintTextColor(muted);search.setHint("履歴を検索");search.setPadding(dp(18),0,dp(18),0);search.setBackground(shape(0x25000000,18));add(controls,search,48);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();limit=100;reload();}public void afterTextChanged(Editable e){}});
        gap(controls,10);LinearLayout filter=row();all=text("すべて",14,white,true);favorites=text("固定済み",14,white,true);for(TextView v:new TextView[]{all,favorites}){v.setGravity(Gravity.CENTER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(40),1);if(v==favorites)lp.leftMargin=dp(8);filter.addView(v,lp);}add(controls,filter,40);
        gap(controls,9);TextView status=text("取得：PANTHEON表示中・共有から保存",12,muted,false);add(controls,status,-2);
        list=new ListView(this);list.setDivider(null);list.setDividerHeight(0);list.setCacheColorHint(0);list.setClipToPadding(false);list.setPadding(dp(16),dp(2),dp(16),dp(12));list.setSelector(new android.graphics.drawable.ColorDrawable(0));root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        empty=text("履歴がありません。\nテキストをコピーしてこの画面に戻るか、共有から保存できます。",14,muted,false);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(24),dp(24),dp(24),dp(24));root.addView(empty,new LinearLayout.LayoutParams(-1,0,1));list.setEmptyView(empty);
        more=text("さらに表示",14,white,true);more.setGravity(Gravity.CENTER);more.setPadding(0,dp(14),0,dp(14));more.setOnClickListener(v->{limit+=100;reload();});list.addFooterView(more,null,true);
        adapter=new BaseAdapter(){public int getCount(){return items.size();}public Object getItem(int i){return items.get(i);}public long getItemId(int i){return items.get(i).id;}public View getView(int i,View recycled,ViewGroup parent){return entryView(items.get(i));}};
        list.setAdapter(adapter);root.requestFocus();reload();
    }
    private void reload(){if(adapter==null)return;items.clear();items.addAll(store.list(query,pinnedOnly,limit));count.setText(store.count()+" 件");press(all,pinnedOnly?0x14000000:0x30ffffff,16,()->{pinnedOnly=false;limit=100;reload();});press(favorites,pinnedOnly?0x30ffffff:0x14000000,16,()->{pinnedOnly=true;limit=100;reload();});more.setVisibility(items.size()>=limit?View.VISIBLE:View.GONE);adapter.notifyDataSetChanged();empty.setVisibility(items.isEmpty()?View.VISIBLE:View.GONE);list.setVisibility(items.isEmpty()?View.GONE:View.VISIBLE);}
    private View entryView(ClipboardStore.Entry e){
        LinearLayout outer=col();outer.setPadding(0,0,0,dp(10));LinearLayout c=col();c.setPadding(dp(18),dp(12),dp(12),dp(14));add(outer,c,-2);
        LinearLayout bar=row();TextView date=text((e.pinned?"固定  ·  ":"")+new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(e.time)),12,muted,false);bar.addView(date,new LinearLayout.LayoutParams(0,-2,1));TextView menu=text("⋮",24,white,true);menu.setGravity(Gravity.CENTER);bar.addView(menu,new LinearLayout.LayoutParams(dp(44),dp(44)));press(menu,0x14000000,20,()->entryMenu(menu,e));menu.setContentDescription("履歴の操作");add(c,bar,44);
        TextView body=text(e.preview,16,white,false);body.setMaxLines(5);body.setEllipsize(TextUtils.TruncateAt.END);body.setLineSpacing(dp(2),1);add(c,body,-2);press(c,0x25000000,24,()->copy(e.id));c.setOnLongClickListener(v->{entryMenu(menu,e);return true;});return outer;
    }
    private void showMenu(View anchor,String[] labels,String[] icons,java.util.function.IntConsumer selected){if(activeMenu!=null)activeMenu.dismiss();activeMenu=PantheonMenu.show(anchor,base==0xff343054?0xff50436d:0xff253e6d,white,labels,icons,selected);activeMenu.setOnDismissListener(()->activeMenu=null);}
    private void mainMenu(View anchor){showMenu(anchor,new String[]{"現在のコピーを保存","通常履歴を一括削除","取得方法について"},new String[]{"copy","trash","info"},i->{if(i==0){getWindow().getDecorView().postDelayed(()->{if(isFinishing())return;boolean ok=store.capture(this,true);reload();Toast.makeText(this,ok?"保存しました":"取得できるテキストがありません",Toast.LENGTH_SHORT).show();},200);}else if(i==1){new AlertDialog.Builder(this).setTitle("通常履歴を削除").setMessage("固定済みの履歴は残ります。").setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{store.clearUnpinned();reload();}).show();}else new AlertDialog.Builder(this).setTitle("取得方法").setMessage("Androidの標準機能で、PANTHEONにフォーカスがある間のコピーと、アプリに戻ったときの最新コピーを保存します。ほかのアプリにいる間の全コピーは取得できません。共有からも直接保存できます。履歴は端末内にのみ保存します。").setPositiveButton("閉じる",null).show();});}
    private void entryMenu(View anchor,ClipboardStore.Entry e){showMenu(anchor,new String[]{"コピー","全文を表示",e.pinned?"固定を解除":"固定する","共有","削除"},new String[]{"copy","info","pin","external","trash"},i->{switch(i){case 0:copy(e.id);break;case 1:detail(e.id);break;case 2:store.pin(e.id,!e.pinned);reload();break;case 3:share(e.id);break;case 4:new AlertDialog.Builder(this).setTitle("履歴を削除").setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{store.delete(e.id);reload();}).show();break;}});}
    private void copy(long id){String value=store.read(id);if(value==null)return;try{clipboard.setPrimaryClip(ClipData.newPlainText("PANTHEON",value));store.save(value);reload();Toast.makeText(this,"コピーしました",Toast.LENGTH_SHORT).show();}catch(RuntimeException e){Toast.makeText(this,"コピーできませんでした",Toast.LENGTH_SHORT).show();}}
    private void share(long id){String value=store.read(id);if(value==null)return;Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,value);try{startActivity(Intent.createChooser(i,"共有"));}catch(RuntimeException e){Toast.makeText(this,"共有できませんでした",Toast.LENGTH_SHORT).show();}}
    private void detail(long id){String value=store.read(id);if(value==null)return;Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);LinearLayout root=col();root.setBackgroundColor(base);LinearLayout bar=row();bar.setPadding(dp(20),0,dp(12),0);TextView back=text("‹  コピー内容",20,white,true);bar.addView(back,new LinearLayout.LayoutParams(0,-2,1));back.setOnClickListener(v->d.dismiss());TextView copy=text("コピー",14,white,true);copy.setGravity(Gravity.CENTER);bar.addView(copy,new LinearLayout.LayoutParams(dp(72),dp(44)));press(copy,0x18ffffff,16,()->copy(id));add(root,bar,56);ScrollView sc=new ScrollView(this);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));TextView content=text(value,16,white,false);content.setTextIsSelectable(true);content.setPadding(dp(24),dp(18),dp(24),dp(24));sc.addView(content);d.setContentView(root);d.show();if(d.getWindow()!=null)d.getWindow().setLayout(-1,-1);}
}
