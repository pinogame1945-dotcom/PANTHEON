package com.pantheon.personal;

import android.app.Activity;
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
    private TextView count, all, favorites, empty, more, addNote, captureStatus;
    private boolean pinnedOnly=false;
    private int limit=100;
    private String query="";
    private android.widget.PopupWindow activeMenu;
    private final ArrayList<ClipboardStore.Entry> items=new ArrayList<>();
    private BaseAdapter adapter;
    private int dp(float n) {
        return Math.round(n*getResources().getDisplayMetrics().density);
    }
    private GradientDrawable shape(int color,int r) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        return d;
    }
    private void press(View v,int color,int r,Runnable action) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff),shape(color,r),shape(0xffffffff,r)));
        v.setOnClickListener(w->action.run());
        v.setFocusable(true);
    }
    private TextView text(String value,float sp,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }
    private LinearLayout col() {
        LinearLayout x=new LinearLayout(this);
        x.setOrientation(LinearLayout.VERTICAL);
        return x;
    }
    private LinearLayout row() {
        LinearLayout x=new LinearLayout(this);
        x.setGravity(Gravity.CENTER_VERTICAL);
        return x;
    }
    private void add(LinearLayout p,View v,int h) {
        p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));
    }
    private void gap(LinearLayout p,int h) {
        add(p,new View(this),h);
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if(getIntent().getBooleanExtra("dawn",false)) {
            base=0xff343054;
            top=0xff7b80c8;
        }
        store=ClipboardStore.get(this);
        clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        pinnedOnly=getIntent().getBooleanExtra("notes",false);
        build();
        if(saved==null)handleShare(getIntent());
        else {
            pinnedOnly=saved.getBoolean("pinned");
            query=saved.getString("query","");
            search.setText(query);
            reload();
        }
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleShare(i);
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        b.putBoolean("pinned",pinnedOnly);
        b.putString("query",query);
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume() {
        super.onResume();
        listener=()->{
            if(hasWindowFocus()&&store.capture(this))reload();
        };
        clipboard.addPrimaryClipChangedListener(listener);
    }
    @Override protected void onPause() {
        if(listener!=null) {
            clipboard.removePrimaryClipChangedListener(listener);
            listener=null;
        }
        super.onPause();
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus&&store!=null) {
            getWindow().getDecorView().postDelayed(()->{
                if(hasWindowFocus()&&!isFinishing()&&store.capture(this))reload();
            },150);
        }
    }
    @Override protected void onDestroy() {
        if(activeMenu!=null)activeMenu.dismiss();
        super.onDestroy();
    }
    private void handleShare(Intent i) {
        if(Intent.ACTION_SEND.equals(i.getAction())&&"text/plain".equals(i.getType())) {
            CharSequence t=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if(t!=null&&t.length()>0) {
                store.save(t.toString());
                pinnedOnly=false;
                query="";
                search.setText("");
                reload();
                feedback(getWindow(),"履歴に保存しました");
            }
        }
    }
    private void build() {
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(base);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        LinearLayout header=col();
        header.setPadding(dp(24),dp(16),dp(24),dp(18));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            top,base
        }));
        add(root,header,-2);
        add(header,PantheonHeader.create(this,"クリップボード",white,this::finish,"⋮",this::mainMenu),48);
        gap(header,15);
        count=text("0 件",43,white,false);
        add(header,count,-2);
        LinearLayout controls=col();
        controls.setPadding(dp(16),0,dp(16),dp(10));
        add(root,controls,-2);
        search=new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(white);
        search.setHintTextColor(muted);
        search.setHint("履歴を検索");
        search.setPadding(dp(18),0,dp(18),0);
        search.setBackground(shape(0x25000000,18));
        add(controls,search,48);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                query=s.toString();
                limit=100;
                reload();
            }
            public void afterTextChanged(Editable e) {}
        });
        gap(controls,10);
        LinearLayout filter=row();
        all=text("履歴",14,white,true);
        favorites=text("メモ",14,white,true);
        for(TextView v:new TextView[]{
            all,favorites
        }) {
            v.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(40),1);
            if(v==favorites)lp.leftMargin=dp(8);
            filter.addView(v,lp);
        }
        add(controls,filter,40);
        gap(controls,9);
        captureStatus=text("取得：PANTHEON表示中・共有から保存",12,muted,false);
        add(controls,captureStatus,-2);
        list=new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setClipToPadding(false);
        list.setPadding(dp(16),dp(2),dp(16),dp(12));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        FrameLayout area=new FrameLayout(this);
        root.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        area.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=text("履歴がありません。\nテキストをコピーしてこの画面に戻るか、共有から保存できます。",14,muted,false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24),dp(24),dp(24),dp(24));
        area.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        list.setEmptyView(empty);
        more=text("さらに表示",14,white,true);
        more.setGravity(Gravity.CENTER);
        more.setPadding(0,dp(14),0,dp(14));
        more.setOnClickListener(v->{
            limit+=100;
            reload();
        });
        list.addFooterView(more,null,true);
        adapter=new BaseAdapter() {
            public int getCount() {
                return items.size();
            }
            public Object getItem(int i) {
                return items.get(i);
            }
            public long getItemId(int i) {
                return items.get(i).id;
            }
            public View getView(int i,View recycled,ViewGroup parent) {
                return entryView(items.get(i));
            }
        };
        list.setAdapter(adapter);
        addNote=text("+",32,white,false);
        addNote.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams fab=new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.BOTTOM|Gravity.RIGHT);
        fab.rightMargin=dp(22);
        fab.bottomMargin=dp(20);
        area.addView(addNote,fab);
        press(addNote,0xff435e96,28,()->editNote(-1,"",""));
        addNote.setContentDescription("新規メモ");
        addNote.setElevation(dp(5));
        root.requestFocus();
        reload();
    }
    private void switchTab(boolean notes) {
        pinnedOnly=notes;
        limit=100;
        reload();
    }
    private void reload() {
        if(adapter==null||addNote==null)return;
        items.clear();
        items.addAll(store.list(query,pinnedOnly,limit));
        count.setText(store.count(pinnedOnly)+" 件");
        press(all,pinnedOnly?0x14000000:0x30ffffff,16,()->switchTab(false));
        press(favorites,pinnedOnly?0x30ffffff:0x14000000,16,()->switchTab(true));
        search.setHint(pinnedOnly?"メモを検索":"履歴を検索");
        captureStatus.setVisibility(pinnedOnly?View.GONE:View.VISIBLE);
        addNote.setVisibility(pinnedOnly?View.VISIBLE:View.GONE);
        list.setPadding(dp(16),dp(2),dp(16),dp(pinnedOnly?88:12));
        empty.setText(!query.isEmpty()?"一致する項目がありません。":pinnedOnly?"メモがありません。":"履歴がありません。");
        more.setVisibility(items.size()>=limit?View.VISIBLE:View.GONE);
        adapter.notifyDataSetChanged();
        empty.setVisibility(items.isEmpty()?View.VISIBLE:View.GONE);
        list.setVisibility(items.isEmpty()?View.GONE:View.VISIBLE);
    }
    private View entryView(ClipboardStore.Entry e) {
        LinearLayout outer=col();
        outer.setPadding(0,0,0,dp(10));
        LinearLayout c=col();
        c.setPadding(dp(18),dp(8),dp(12),dp(12));
        add(outer,c,-2);
        LinearLayout bar=row();
        TextView date=text(new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(e.time)),12,muted,false);
        bar.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        TextView menu=text("⋮",24,white,true);
        menu.setGravity(Gravity.CENTER);
        bar.addView(menu,new LinearLayout.LayoutParams(dp(44),dp(40)));
        press(menu,0x14000000,20,()->entryMenu(menu,e));
        menu.setContentDescription(e.note?"メモの操作":"履歴の操作");
        add(c,bar,40);
        if(!e.title.isEmpty()) {
            TextView title=text(e.title,17,white,true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            add(c,title,-2);
            gap(c,5);
        }
        if(!e.preview.isEmpty()) {
            TextView body=text(e.preview,16,white,false);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setLineSpacing(dp(2),1);
            add(c,body,-2);
        }
        press(c,0x25000000,24,()->openEntry(e));
        c.setHapticFeedbackEnabled(false);
        c.setOnLongClickListener(v->{
            copy(e,getWindow());
            return true;
        });
        return outer;
    }
    private void openEntry(ClipboardStore.Entry e) {
        String value=store.read(e.id,e.note);
        if(value==null)return;
        if(e.note)editNote(e.id,e.title,value);
        else detail(e,value);
    }
    private void showMenu(View anchor,String[] labels,String[] icons,java.util.function.IntConsumer selected) {
        if(activeMenu!=null)activeMenu.dismiss();
        activeMenu=PantheonMenu.show(anchor,base==0xff343054?0xff50436d:0xff253e6d,white,labels,icons,selected);
        activeMenu.setOnDismissListener(()->activeMenu=null);
    }
    private void feedback(android.view.Window w,String text) {
        PantheonFeedback.show(w,text,white,base==0xff343054?0xff50436d:0xff253e6d);
    }
    private void mainMenu(View anchor) {
        if(pinnedOnly) {
            showMenu(anchor,new String[]{
                "新規メモ","取得方法について"
            },new String[]{
                "plus","info"
            },i->{
                if(i==0)editNote(-1,"","");
                else captureHelp();
            });
            return;
        }
        showMenu(anchor,new String[]{
            "現在のコピーを保存","履歴を一括削除","取得方法について"
        },new String[]{
            "copy","trash","info"
        },i->{
            if(i==0) {
                getWindow().getDecorView().postDelayed(()->{
                    if(isFinishing())return;
                    boolean ok=store.capture(this,true);
                    reload();
                    feedback(getWindow(),ok?"保存しました":"取得できるテキストがありません");
                },200);
            }
            else if(i==1)PantheonDialog.confirm(this,"履歴を削除","メモは残ります。","取消","削除",()->{
                store.clearHistory();
                reload();
            });
            else captureHelp();
        });
    }
    private void captureHelp() {
        PantheonDialog.info(this,"取得方法","PANTHEON表示中と、アプリに戻ったときの最新コピーを保存します。他のアプリにいる間の全コピーは取得できません。共有からも保存できます。履歴とメモは端末内に保存します。");
    }
    private void entryMenu(View anchor,ClipboardStore.Entry e) {
        showMenu(anchor,new String[]{
            "コピー",e.note?"編集":"全文を表示",e.note?"メモを複製":"メモに保存","共有","削除"
        },new String[]{
            "copy",e.note?"edit":"info",e.note?"copy":"plus","external","trash"
        },i->{
            switch(i) {
                case 0:copy(e,getWindow());
                break;
                case 1:openEntry(e);
                break;
                case 2:{
                    String value=store.read(e.id,e.note);
                    if(value!=null)editNote(-1,e.title,value);
                    break;
                }
                case 3:share(e);
                break;
                case 4:PantheonDialog.confirm(this,e.note?"メモを削除":"履歴を削除","","取消","削除",()->{
                    store.delete(e.id,e.note);
                    reload();
                });
                break;
            }
        });
    }
    private void copy(ClipboardStore.Entry e,android.view.Window window) {
        String value=store.read(e.id,e.note);
        if(value==null||value.isEmpty()) {
            feedback(window,"コピーする本文がありません");
            return;
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText("PANTHEON",value));
        }
        catch(RuntimeException err) {
            feedback(window,"コピーできませんでした");
            return;
        }
        if(window!=null)window.getDecorView().performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        feedback(window,"コピーしました");
        try {
            store.save(value);
            reload();
        } catch(RuntimeException ignored) {}
    }
    private void share(ClipboardStore.Entry e) {
        String value=store.read(e.id,e.note);
        if(value==null)return;
        Intent i=new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT,value);
        try {
            startActivity(Intent.createChooser(i,"共有"));
        } catch(RuntimeException err) {
            feedback(getWindow(),"共有できませんでした");
        }
    }
    private void detail(ClipboardStore.Entry e,String value) {
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        LinearLayout bar=PantheonHeader.create(this,"コピー内容",white,d::dismiss,"コピー",v->copy(e,d.getWindow()));
        bar.setPadding(dp(16),0,dp(16),0);
        add(root,bar,56);
        ScrollView sc=new ScrollView(this);
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        TextView content=text(value,16,white,false);
        content.setTextIsSelectable(true);
        content.setPadding(dp(24),dp(18),dp(24),dp(24));
        sc.addView(content);
        d.setContentView(root);
        d.show();
        if(d.getWindow()!=null) {
            d.getWindow().setStatusBarColor(top);
            d.getWindow().setNavigationBarColor(base);
            d.getWindow().setLayout(-1,-1);
        }
    }
    private EditText field(String value,String hint,boolean single) {
        EditText e=new EditText(this);
        e.setTextSize(single?18:16);
        e.setTextColor(white);
        e.setHintTextColor(muted);
        e.setHint(hint);
        e.setSingleLine(single);
        e.setPadding(dp(18),dp(14),dp(18),dp(14));
        e.setBackground(shape(0x25000000,18));
        if(!single) {
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setGravity(Gravity.TOP|Gravity.LEFT);
            e.setHorizontallyScrolling(false);
            e.setMinLines(5);
        }
        else e.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(160)
        });
        e.setText(value);
        e.setSaveEnabled(false);
        return e;
    }
    private void editNote(long id,String originalTitle,String originalBody) {
        Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=col();
        root.setBackgroundColor(base);
        root.setFocusableInTouchMode(true);
        EditText title=field(originalTitle,"タイトル（任意）",true),content=field(originalBody,"本文",false);
        Runnable close=()->{
            if(!title.getText().toString().equals(originalTitle)||!content.getText().toString().equals(originalBody)) {
                PantheonDialog.confirm(this,"変更を破棄しますか？","保存していない変更は失われます。","戻る","破棄",d::dismiss);
            } else d.dismiss();
        };
        LinearLayout bar=PantheonHeader.create(this,id<0?"新規メモ":"メモ編集",white,close,"保存",v->{
            try {
                long saved=store.saveNote(id,title.getText().toString(),content.getText().toString());
                if(saved<0) {
                    feedback(d.getWindow(),"タイトルまたは本文を入力してください");
                    return;
                }
                d.dismiss();
                pinnedOnly=true;
                query="";
                limit=100;
                search.setText("");
                reload();
                feedback(getWindow(),"保存しました");
            } catch(RuntimeException ex) {
                feedback(d.getWindow(),"保存できませんでした");
            }
        });
        bar.setPadding(dp(16),0,dp(16),0);
        add(root,bar,56);
        LinearLayout form=col();
        form.setPadding(dp(16),dp(12),dp(16),dp(16));
        root.addView(form,new LinearLayout.LayoutParams(-1,0,1));
        add(form,title,-2);
        gap(form,12);
        form.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        d.setContentView(root);
        d.setOnKeyListener((dialog,key,event)->{
            if(key==android.view.KeyEvent.KEYCODE_BACK&&event.getAction()==android.view.KeyEvent.ACTION_UP) {
                close.run();
                return true;
            }
            return false;
        });
        d.show();
        if(d.getWindow()!=null) {
            d.getWindow().setStatusBarColor(top);
            d.getWindow().setNavigationBarColor(base);
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            d.getWindow().setLayout(-1,-1);
        }
        root.requestFocus();
    }
}
