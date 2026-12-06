package com.pantheon.personal;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Project/thread navigation and chronological chat, independent of the Sites backend. */
public final class NexusActivity extends Activity {
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int white=0xfff7f8ff,muted=0xffc1cce5,accent=0xffa2d5ff;
    private int base=0xff102c60,top=0xff4f5de7,limit=80;
    private NexusStore store;
    private NexusCredentials credentials;
    private LinearLayout root,body,header,composer;
    private ScrollView scroll;
    private EditText input;
    private TextView send,status,modeButton,stopButton;
    private String project,thread,signature="";
    private final Map<String,String> drafts=new HashMap<>();
    private volatile boolean resumed,destroyed;
    private boolean busy;
    private final Runnable tick=()->refresh();
    private int dp(float n) {
        return PantheonHeader.dp(this,n);
    }
    private GradientDrawable shape(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    private LinearLayout col() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return t;
    }
    private void add(LinearLayout p,View v,int h) {
        p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));
    }
    private TextView button(String title,Runnable click) {
        TextView t=text(title,14,white,true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12),dp(8),dp(12),dp(8));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),shape(0x30ffffff,14),shape(0xffffffff,14)));
        t.setOnClickListener(v->click.run());
        t.setFocusable(true);
        t.setMinHeight(dp(44));
        return t;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if(getIntent().getBooleanExtra("dawn",false)) {
            base=0xff343054;
            top=0xff7b80c8;
        }
        store=NexusStore.get(this);
        credentials=new NexusCredentials(this);
        getWindow().setStatusBarColor(top);
        getWindow().setNavigationBarColor(base);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if(b!=null) {
            project=b.getString("project");
            thread=b.getString("thread");
            if(thread!=null)drafts.put(thread,b.getString("draft",""));
        }
        if(b==null&&getIntent().hasExtra("memoria_thread")){
            project=getIntent().getStringExtra("memoria_project");thread=getIntent().getStringExtra("memoria_thread");
        }
        if(store.name("projects",project)==null) {
            project=null;
            thread=null;
        }
        else if(store.name("threads",thread)==null)thread=null;
        build();
        if(getIntent().getBooleanExtra("background_test",false))root.post(()->NexusBackgroundJob.show(this));
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        stashDraft();
        b.putString("project",project);
        b.putString("thread",thread);
        if(thread!=null)b.putString("draft",drafts.get(thread));
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        refresh();
    }
    @Override protected void onPause() {
        resumed=false;
        main.removeCallbacks(tick);
        stashDraft();
        super.onPause();
    }
    @Override protected void onDestroy() {
        destroyed=true;
        main.removeCallbacks(tick);
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        back();
    }
    private void stashDraft() {
        if(thread!=null&&input!=null)drafts.put(thread,input.getText().toString());
    }
    private void navigate(String p,String t) {
        stashDraft();
        if(input!=null) {
            ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);
        }
        project=p;
        thread=t;
        limit=80;
        build();
    }
    private void back() {
        if(thread!=null)navigate(project,null);
        else if(project!=null)navigate(null,null);
        else finish();
    }
    private void build() {
        signature="";
        input=null;
        send=null;
        composer=null;
        modeButton=null;
        stopButton=null;
        root=col();
        root.setBackgroundColor(base);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        header=col();
        header.setPadding(dp(16),dp(12),dp(16),dp(8));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{
            top,base
        }));
        add(root,header,-2);
        String title=thread!=null?store.name("threads",thread):project!=null?store.name("projects",project):"NEXUS";
        add(header,PantheonHeader.create(this,title,white,this::back,"⋮",this::menu),48);
        status=text("",12,muted,false);
        add(header,status,-2);
        if(thread!=null) {
            LinearLayout modes=new LinearLayout(this);
            modes.setGravity(Gravity.CENTER_VERTICAL);
            add(header,modes,44);
            modeButton=button(NexusConversation.label(store.mode(thread))+" ▾",this::chooseMode);
            modes.addView(modeButton,new LinearLayout.LayoutParams(0,-1,1));
            stopButton=button("中継停止",this::stopRelay);
            LinearLayout.LayoutParams st=new LinearLayout.LayoutParams(dp(100),-1);
            st.leftMargin=dp(8);
            modes.addView(stopButton,st);
        }
        if(thread==null) {
            TextView create=button(project==null?"＋ 新規プロジェクト":"＋ 新規スレッド",this::create);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(46));
            cp.topMargin=dp(10);
            header.addView(create,cp);
        }
        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=col();
        body.setPadding(dp(16),dp(8),dp(16),dp(8));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        if(thread!=null) {
            composer=col();
            composer.setPadding(dp(12),dp(8),dp(12),dp(12));
            add(root,composer,-2);
            LinearLayout line=new LinearLayout(this);
            line.setGravity(Gravity.BOTTOM);
            add(composer,line,-2);
            input=new EditText(this);
            input.setTextColor(white);
            input.setHintTextColor(muted);
            input.setHint("メッセージを入力");
            input.setTextSize(16);
            input.setGravity(Gravity.TOP|Gravity.START);
            input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(NexusConversation.MAX)
            });
            input.setMinLines(1);
            input.setMaxLines(5);
            input.setPadding(dp(12),dp(12),dp(12),dp(12));
            input.setBackground(shape(0x30000000,18));
            line.addView(input,new LinearLayout.LayoutParams(0,-2,1));
            input.setText(drafts.getOrDefault(thread,""));
            send=button("送信",this::send);
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(66),dp(48));
            sp.leftMargin=dp(8);
            line.addView(send,sp);
        }
        root.requestFocus();
        render(true);
    }
    private void menu(View anchor) {
        if(project==null)PantheonMenu.show(anchor,base,white,new String[]{
            "ChatGPT認証設定","モガドール認証設定","回答を更新","バックグラウンド試験"
        },new String[]{
            "edit","edit","refresh","refresh"
        },i->{
            if(i==0)settings();
            else if(i==1)museSettings();
            else if(i==2)refresh();
            else NexusBackgroundJob.show(this);
        });
        else PantheonMenu.show(anchor,base,white,new String[]{
            "名前を変更","削除","ChatGPT認証設定","モガドール認証設定","回答を更新"
        },new String[]{
            "edit","trash","edit","edit","refresh"
        },i->{
            if(i==0)rename();
            else if(i==1)confirmDelete(thread==null?"projects":"threads",thread==null?project:thread);
            else if(i==2)settings();
            else if(i==3)museSettings();
            else refresh();
        });
    }
    private void chooseMode() {
        if(thread==null||busy||store.hasOpen(thread)) {
            Toast.makeText(this,"処理が終わってから切り替えてください",Toast.LENGTH_SHORT).show();
            return;
        }
        String id=thread;
        String[] values={
            NexusConversation.CHAT,NexusConversation.MUSE,NexusConversation.ARENA
        };
        String[] labels={
            "ChatGPT","モガドール","COLOSSEUM（両AIにこのスレッドの文脈を送信）"
        };
        int selected=Arrays.asList(values).indexOf(store.mode(id));
        PantheonDialog.choose(this,"会話モード",labels,selected,i->{
            try {
                store.setMode(id,values[i]);
                updateStatus();
            }
            catch(Exception e) {
                Toast.makeText(this,"処理中は変更できません",Toast.LENGTH_SHORT).show();
            }
        });
    }
    private void stopRelay() {
        if(thread==null)return;
        store.stop(thread);
        signature="";
        render(false);
        Toast.makeText(this,"次の中継を停止しました。送信済みの依頼は継続します。",Toast.LENGTH_SHORT).show();
    }
    private void confirmDelete(String table,String id) {
        String name=store.name(table,id);
        if(name==null)return;
        boolean isProject="projects".equals(table);
        PantheonDialog.confirm(this,"削除しますか？","「"+name+"」"+(isProject?"と配下の全スレッド":"")+"の端末内履歴を削除します。送信済みの依頼・サーバー側の記録は残ります。","取消","削除",()->{
            if(busy) {
                Toast.makeText(this,"通信中です。完了後に削除してください",Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                store.delete(table,id);
                if(isProject&&id.equals(project)) {
                    drafts.clear();
                    input=null;
                    thread=null;
                    project=null;
                    build();
                }
                else if(!isProject&&id.equals(thread)) {
                    drafts.remove(id);
                    input=null;
                    thread=null;
                    build();
                }
                else {
                    if(!isProject)drafts.remove(id);
                    signature="";
                    render(false);
                }
            } catch(Exception e) {
                Toast.makeText(this,"削除できませんでした",Toast.LENGTH_SHORT).show();
            }
        });
    }
    private void create() {
        if(project==null)nameDialog("新規プロジェクト","",n->navigate(store.createProject(n),null));
        else nameDialog("新規スレッド","",n->navigate(project,store.createThread(project,n)));
    }
    private void rename() {
        String table=thread==null?"projects":"threads",id=thread==null?project:thread;
        nameDialog("名前を変更",store.name(table,id),n->{
            stashDraft();
            store.rename(table,id,n);
            build();
        });
    }
    private void styleField(EditText e) {
        e.setTextColor(white);
        e.setHintTextColor(muted);
        e.setBackground(shape(0x24ffffff,12));
        e.setPadding(dp(12),dp(12),dp(12),dp(12));
    }
    private void nameDialog(String title,String initial,Consumer<String> action) {
        EditText e=new EditText(this);
        e.setSingleLine(true);
        e.setFilters(new InputFilter[]{
            new InputFilter.LengthFilter(80)
        });
        e.setText(initial);
        e.setSelection(e.length());
        styleField(e);
        LinearLayout f=col();
        add(f,text("名前",13,muted,true),-2);
        add(f,e,-2);
        PantheonDialog.form(this,title,f,false,()->{
            String n=e.getText().toString().trim();
            if(n.isEmpty()) {
                e.setError("名前を入力してください");
                return false;
            }
            try {
                action.accept(n);
                return true;
            } catch(Exception ex) {
                e.setError("保存できませんでした");
                return false;
            }
        });
    }
    private void settings() {
        if(destroyed||isFinishing())return;
        LinearLayout form=col();
        add(form,text("NEXUS APIトークンとSitesサービストークンを登録します。既存の値は表示しません。",14,muted,false),-2);
        EditText api=secret("NEXUS API token"),sites=secret("Sites service token");
        styleField(api);
        styleField(sites);
        add(form,new View(this),12);
        add(form,api,-2);
        add(form,new View(this),10);
        add(form,sites,-2);
        PantheonDialog.form(this,"NEXUS 認証設定",form,true,()->{
            String a=api.getText().toString().trim(),s=sites.getText().toString().trim();
            if(a.isEmpty()||s.isEmpty()) {
                api.setError("両方のトークンを入力");
                return false;
            }
            try {
                credentials.save(a,s);
                api.setText("");
                sites.setText("");
                signature="";
                render(false);
                refresh();
                return true;
            }
            catch(Exception e) {
                api.setError("認証情報を保存できませんでした");
                return false;
            }
        });
    }
    private void museSettings() {
        if(destroyed||isFinishing())return;
        LinearLayout form=col();
        add(form,text("MUSE BRIDGEのPANTHEON用トークンを入力してください。Muse用トークンは不要です。",14,muted,false),-2);
        EditText token=secret("PANTHEON用トークン");
        styleField(token);
        add(form,new View(this),12);
        add(form,token,-2);
        PantheonDialog.form(this,"モガドール認証設定",form,true,()->{
            try {
                credentials.saveMuse(token.getText().toString());
                token.setText("");
                signature="";
                render(false);
                refresh();
                return true;
            }
            catch(Exception e) {
                token.setError("トークンを確認してください");
                return false;
            }
        });
    }
    private boolean ready(String actor) {
        if(credentials.ready(actor))return true;
        if(NexusConversation.MUSE.equals(actor))museSettings();
        else settings();
        return false;
    }
    private EditText secret(String hint) {
        EditText e=new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setFilters(new InputFilter[]{
            new InputFilter.LengthFilter(16384)
        });
        return e;
    }
    private void send() {
        if(thread==null||busy)return;
        String mode=store.mode(thread);
        if(NexusConversation.ARENA.equals(mode)) {
            if(!ready(NexusConversation.CHAT)||!ready(NexusConversation.MUSE))return;
        }
        else if(!ready(mode))return;
        if(store.hasOpen(thread)) {
            Toast.makeText(this,"このスレッドの回答を待ってください",Toast.LENGTH_SHORT).show();
            return;
        }
        String p=input.getText().toString(),target=thread;
        if(p.trim().isEmpty()) {
            input.setError("メッセージを入力してください");
            return;
        }
        if(NexusConversation.ARENA.equals(mode)&&p.length()>NexusConversation.ARENA_INPUT_MAX) {
            input.setError("COLOSSEUMでは最大15,000文字");
            return;
        }
        input.setText("");
        drafts.remove(target);
        execute(()->{
            String id;
            try {
                id=store.enqueue(target,p);
            }
            catch(Exception e) {
                main.post(()->{
                    if(!destroyed) {
                        if(target.equals(thread)&&input.getText().length()==0)input.setText(p);
                        else drafts.put(target,p);
                        Toast.makeText(this,"依頼を保存できませんでした",Toast.LENGTH_LONG).show();
                    }
                });
                return;
            }
            main.post(()->{
                if(!destroyed&&target.equals(thread))render(true);
            });
            post(id);
        },target);
    }
    private void post(String requestId) {
        NexusStore.Row row=store.find(requestId);
        if(row==null||row.jobId!=null||!store.beginPost(requestId))return;
        try {
            NexusClient.Job job=new NexusClient(credentials.loadFor(row.actor),row.actor).create(row.requestId,row.prompt);
            store.save(row.requestId,job);
        }
        catch(Exception e) {
            store.error(requestId,NexusClient.errorMessage(e));
        }
    }
    private void retry(NexusStore.Row row) {
        if(busy)return;
        if(!ready(row.actor))return;
        execute(()->post(row.requestId),row.threadId);
    }
    private void refresh() {
        if(destroyed||!resumed||busy)return;
        main.removeCallbacks(tick);
        ArrayList<NexusStore.Row> pending=store.pending(),queued=store.queued();
        if(pending.isEmpty()&&queued.isEmpty()) {
            render(false);
            main.postDelayed(tick,3000);
            return;
        }
        execute(()->{
            Set<String> blocked=new HashSet<>();
            for(NexusStore.Row r:pending) {
                if(blocked.contains(r.actor)||!credentials.ready(r.actor))continue;
                try {
                    store.save(r.requestId,new NexusClient(credentials.loadFor(r.actor),r.actor).get(r.jobId));
                }
                catch(Exception e) {
                    store.error(r.requestId,NexusClient.errorMessage(e));
                    if(e instanceof NexusClient.ApiException&&(((NexusClient.ApiException)e).http==401||((NexusClient.ApiException)e).http==403))blocked.add(r.actor);
                }
            }
            for(NexusStore.Row r:store.queued()) {
                if(resumed&&!destroyed&&!blocked.contains(r.actor)&&credentials.ready(r.actor))post(r.requestId);
            }
        },null);
    }
    private void execute(Runnable operation,String jumpThread) {
        if(busy||destroyed)return;
        busy=true;
        main.removeCallbacks(tick);
        updateStatus();
        WORKER.execute(()->{
            String failure=null;
            try {
                operation.run();
            } catch(Exception e) {
                failure="端末の依頼データを処理できませんでした";
            }
            final String error=failure;
            main.post(()->{
                if(destroyed)return;
                busy=false;
                render(jumpThread!=null&&jumpThread.equals(thread));
                if(error!=null)Toast.makeText(this,error,Toast.LENGTH_LONG).show();
                if(resumed)main.postDelayed(tick,3000);
            });
        });
    }
    private String date(long time) {
        return new SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(time));
    }
    private void updateStatus() {
        String count=store.openCount()>0?" · 未完了 "+store.openCount()+"件":"";
        String mode=thread==null?NexusConversation.CHAT:store.mode(thread);
        String prefix=thread!=null?store.name("projects",project)+" / "+NexusConversation.label(mode):project!=null?"スレッド一覧":"プロジェクト一覧";
        boolean configured=NexusConversation.ARENA.equals(mode)?credentials.configured()&&credentials.museConfigured():credentials.ready(mode);
        if(modeButton!=null)modeButton.setText(NexusConversation.label(mode)+" ▾");
        if(stopButton!=null)stopButton.setVisibility(NexusConversation.ARENA.equals(mode)&&store.hasOpen(thread)&&!store.stopped(thread)?View.VISIBLE:View.GONE);
        status.setText(prefix+count+(busy?" · 通信中":"")+(!configured?" · 認証未設定":""));
        if(send!=null) {
            boolean open=store.hasOpen(thread);
            send.setAlpha(busy||open?.5f:1f);
            send.setEnabled(!busy&&!open);
        }
    }
    private void render(boolean bottom) {
        updateStatus();
        if(thread==null) {
            renderList();
            return;
        }
        ArrayList<NexusStore.Row> data=store.recent(thread,limit);
        Collections.reverse(data);
        StringBuilder key=new StringBuilder(thread).append(limit);
        for(NexusStore.Row r:data)key.append(Arrays.asList(r.requestId,r.jobId,r.status,r.answer,r.error,r.completedAt,r.delivery).toString()).append('\n');
        String next=key.toString();
        if(next.equals(signature)&&!bottom)return;
        signature=next;
        int oldY=scroll.getScrollY(),oldHeight=body.getHeight();
        boolean atBottom=oldHeight-scroll.getHeight()-oldY<dp(100);
        body.removeAllViews();
        if(data.isEmpty()) {
            TextView empty=text("このスレッドの最初のメッセージを送ってください。",15,muted,false);
            empty.setPadding(dp(4),dp(24),dp(4),0);
            add(body,empty,-2);
        }
        if(data.size()>=limit)add(body,button("以前のメッセージを表示",()->{
            limit+=80;
            signature="";
            render(false);
            scroll.post(()->scroll.scrollTo(0,Math.max(0,oldY+body.getHeight()-oldHeight)));
        }),44);
        for(NexusStore.Row r:data) {
            String actor=NexusConversation.label(r.actor);
            String state="completed".equals(r.status)?"":"claimed".equals(r.status)?" · 生成中":"pending".equals(r.status)?" · 回答待ち":"queued".equals(r.status)?" · 中継待ち":"cancelled".equals(r.status)?" · 停止":" · 送信未確認";
            if(!r.userText.isEmpty())bubble("YOU · "+date(r.createdLocal),r.userText,true);
            if("completed".equals(r.status))bubble(actor,r.answer==null?"":r.answer,false);
            else if(!"cancelled".equals(r.status))bubble(actor,state.trim(),false);
            if(r.error!=null)add(body,text(r.error,12,0xffffc2af,false),-2);
            if(r.jobId==null&&"unsent".equals(r.status))add(body,button("同じ依頼IDで再送",()->retry(r)),44);
            if(r.jobId==null&&"queued".equals(r.status)&&!credentials.ready(r.actor))add(body,button(actor+"認証設定",()->ready(r.actor)),44);
        }
        final ScrollView target=scroll;
        target.post(()->{
            if(target!=scroll)return;
            if(bottom||atBottom)target.fullScroll(View.FOCUS_DOWN);
            else target.scrollTo(0,oldY);
        });
    }
    private void bubble(String label,String message,boolean own) {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(own?Gravity.RIGHT:Gravity.LEFT);
        LinearLayout box=col();
        box.setBackground(shape(own?0xff31538b:0x33000000,18));
        box.setPadding(dp(13),dp(9),dp(13),dp(11));
        int width=Math.max(dp(140),(int)((getResources().getDisplayMetrics().widthPixels-dp(32))*.84f));
        TextView meta=text(label,11,own?white:accent,true);
        meta.setMaxWidth(width-dp(26));
        add(box,meta,-2);
        TextView m=text(message,16,white,false);
        m.setTextIsSelectable(true);
        m.setMaxWidth(width-dp(26));
        m.setPadding(0,dp(4),0,0);
        add(box,m,-2);
        row.addView(box,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(5);
        lp.bottomMargin=dp(7);
        body.addView(row,lp);
    }
    private void renderList() {
        boolean projects=project==null;
        ArrayList<NexusStore.Item> items=projects?store.projects():store.threads(project);
        StringBuilder key=new StringBuilder(projects?"projects":project);
        for(NexusStore.Item i:items)key.append(Arrays.asList(i.id,i.name,i.updated,i.count).toString());
        if(key.toString().equals(signature))return;
        signature=key.toString();
        int y=scroll.getScrollY();
        body.removeAllViews();
        if(items.isEmpty())add(body,text(projects?"プロジェクトを作成してください。":"新規スレッドを作成してください。",15,muted,false),-2);
        for(NexusStore.Item item:items) {
            LinearLayout card=col();
            card.setBackground(shape(0x25000000,18));
            card.setPadding(dp(16),dp(14),dp(16),dp(14));
            add(card,text(item.name,18,white,true),-2);
            TextView info=text(item.count+(projects?" スレッド":" 件 · "+NexusConversation.label(store.mode(item.id)))+" · "+date(item.updated),12,muted,false);
            info.setPadding(0,dp(5),0,0);
            add(card,info,-2);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);
            cp.bottomMargin=dp(10);
            body.addView(card,cp);
            card.setFocusable(true);
            card.setOnClickListener(v->{
                if(projects)navigate(item.id,null);
                else navigate(project,item.id);
            });
            card.setOnLongClickListener(v->{
                confirmDelete(projects?"projects":"threads",item.id);
                return true;
            });
        }
        scroll.post(()->scroll.scrollTo(0,y));
    }
}
