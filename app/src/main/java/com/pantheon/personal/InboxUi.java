package com.pantheon.personal;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.*;
import android.text.style.*;
import android.text.method.LinkMovementMethod;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;

/** Shared INBOX presentation. No HTML or remote content is executed. */
final class InboxUi {
    final Activity a; final int base,top;
    static final int WHITE=0xfff7f8ff,MUTED=0xffbfcce0;
    InboxUi(Activity a){this.a=a;boolean dawn=a.getIntent().getBooleanExtra("dawn",false);base=dawn?0xff343054:0xff102c60;top=dawn?0xff7b80c8:0xff4f5de7;}
    int dp(float n){return PantheonHeader.dp(a,n);}
    LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    void space(LinearLayout l,int n){l.addView(new View(a),new LinearLayout.LayoutParams(-1,dp(n)));}
    void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(CharSequence s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(dp(3),1);return t;}
    TextView label(String s){return text(s,12,MUTED,true);}
    TextView button(String s,Runnable action){TextView t=text(s,14,WHITE,true);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(44));t.setPadding(dp(12),dp(8),dp(12),dp(8));t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),shape(0x20ffffff,14),null));t.setOnClickListener(v->action.run());return t;}
    LinearLayout card(LinearLayout parent){LinearLayout c=col();c.setPadding(dp(14),dp(14),dp(14),dp(14));c.setBackground(shape(0x24000000,18));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);parent.addView(c,lp);return c;}
    static int accent(String sender){return "モガドール".equals(sender)||"muse".equals(sender)?0xffd9bcff:0xffa5e2c4;}
    static String date(long t){return t==0?"—":new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.JAPAN).format(new Date(t));}
    static String fullDate(long t){return t==0?"—":new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",Locale.JAPAN).format(new Date(t));}
    static String serverDate(String s){if(s==null)return "—";try{return date(java.time.Instant.parse(s).toEpochMilli());}catch(Exception ex){return s;}}
    static String serverFullDate(String s){if(s==null)return "—";try{return fullDate(java.time.Instant.parse(s).toEpochMilli());}catch(Exception ex){return s;}}
    void copy(String s){((android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("AI report",s));Toast.makeText(a,"コピーしました",Toast.LENGTH_SHORT).show();}
    final class Page {
        final Dialog dialog;final LinearLayout content;
        Page(String title,String action,java.util.function.Consumer<View> onAction){
            dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
            LinearLayout root=col();root.setBackgroundColor(base);
            LinearLayout head=col();head.setPadding(dp(12),dp(10),dp(12),dp(10));head.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base}));
            add(head,PantheonHeader.create(a,title,WHITE,dialog::dismiss,action,onAction));add(root,head);
            ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            content=col();content.setPadding(dp(18),dp(8),dp(18),dp(24));scroll.addView(content);
            dialog.setContentView(root);dialog.show();Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(top);w.setNavigationBarColor(base);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        }
        void close(){dialog.dismiss();}
    }
    Page page(String title,String action,java.util.function.Consumer<View> onAction){return new Page(title,action,onAction);}
    void menu(View anchor,String[] labels,Runnable[] actions){
        PopupWindow popup=new PopupWindow(a);LinearLayout l=col();l.setPadding(dp(8),dp(8),dp(8),dp(8));l.setBackground(shape(base,18));
        for(int i=0;i<labels.length;i++){final Runnable action=actions[i];TextView b=button(labels[i],()->{popup.dismiss();action.run();});b.setGravity(Gravity.CENTER_VERTICAL);add(l,b);if(i+1<labels.length)space(l,3);}
        popup.setContentView(l);popup.setWidth(dp(220));popup.setHeight(-2);popup.setBackgroundDrawable(shape(base,18));popup.setOutsideTouchable(true);popup.setFocusable(true);popup.setElevation(dp(10));popup.showAsDropDown(anchor,0,0,Gravity.END);
    }
    void confirm(String title,String message,Runnable yes){
        Dialog d=new Dialog(a);LinearLayout l=col();l.setPadding(dp(20),dp(20),dp(20),dp(20));l.setBackground(shape(base,22));
        add(l,text(title,20,WHITE,true));space(l,12);add(l,text(message,15,MUTED,false));space(l,18);
        LinearLayout r=row();weight(r,button("取消",d::dismiss));weight(r,button("削除",()->{d.dismiss();yes.run();}));add(l,r);
        d.setContentView(l);d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-dp(32),dp(420)),-2);}
    }
    void fold(LinearLayout parent,String title,String value){
        LinearLayout c=card(parent);TextView body=text(value,13,MUTED,false);body.setTextIsSelectable(true);body.setVisibility(View.GONE);
        TextView toggle=text("▸  "+title,14,WHITE,true);toggle.setMinHeight(dp(36));toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setOnClickListener(v->{boolean show=body.getVisibility()!=View.VISIBLE;body.setVisibility(show?View.VISIBLE:View.GONE);toggle.setText((show?"▾  ":"▸  ")+title);});add(c,toggle);add(c,body);
    }
    private static final Pattern INLINE=Pattern.compile("\\[([^\\]\\n]+)\\]\\((https?://[^\\s)]+)\\)|(https?://[^\\s<>]+)|\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|\\x60([^\\x60\\n]+)\\x60|(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)");
    private CharSequence inline(String raw){
        SpannableStringBuilder out=new SpannableStringBuilder();Matcher m=INLINE.matcher(raw);int at=0;
        while(m.find()){out.append(raw.substring(at,m.start()));int start=out.length();String link=null;
            if(m.group(1)!=null){out.append(m.group(1));link=m.group(2);}
            else if(m.group(3)!=null){out.append(m.group(3));link=m.group(3);}
            else if(m.group(4)!=null||m.group(5)!=null){out.append(m.group(4)!=null?m.group(4):m.group(5));out.setSpan(new StyleSpan(Typeface.BOLD),start,out.length(),33);}
            else if(m.group(6)!=null){out.append(m.group(6));out.setSpan(new TypefaceSpan("monospace"),start,out.length(),33);}
            else {out.append(m.group(7));out.setSpan(new StyleSpan(Typeface.ITALIC),start,out.length(),33);}
            if(link!=null){final String url=link;out.setSpan(new ClickableSpan(){public void onClick(View v){try{Uri u=Uri.parse(url);if(("https".equals(u.getScheme())||"http".equals(u.getScheme()))&&u.getHost()!=null)a.startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ex){Toast.makeText(a,"リンクを開けません",Toast.LENGTH_SHORT).show();}}},start,out.length(),33);}
            at=m.end();
        }
        out.append(raw.substring(at));return out;
    }
    private TextView rich(String s,int size,boolean bold){TextView t=text(inline(s),size,WHITE,bold);t.setLinkTextColor(0xffa9d7ff);t.setTextIsSelectable(true);t.setMovementMethod(LinkMovementMethod.getInstance());return t;}
    private String[] cells(String line){String x=line.trim();if(x.startsWith("|"))x=x.substring(1);if(x.endsWith("|"))x=x.substring(0,x.length()-1);return x.split("\\|",-1);}
    private boolean separator(String line){if(!line.contains("|"))return false;for(String cell:cells(line))if(!cell.trim().matches(":?-{3,}:?"))return false;return true;}
    private void table(LinearLayout parent,String[] lines,int start,int end){
        HorizontalScrollView scroll=new HorizontalScrollView(a);LinearLayout grid=col();scroll.addView(grid);int count=cells(lines[start]).length;
        for(int i=start;i<end;i++){if(i==start+1)continue;LinearLayout r=row();String[] cols=cells(lines[i]);
            for(int j=0;j<count;j++){TextView t=rich(j<cols.length?cols[j].trim():"",14,i==start);t.setPadding(dp(10),dp(8),dp(10),dp(8));t.setBackground(shape(i==start?0x24ffffff:0x12ffffff,3));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(145),-1);p.rightMargin=dp(2);r.addView(t,p);}add(grid,r);space(grid,2);
        }add(parent,scroll);space(parent,10);
    }
    void markdown(LinearLayout parent,String raw){
        String[] lines=raw.replace("\r\n","\n").split("\n",-1);StringBuilder paragraph=new StringBuilder();
        for(int i=0;i<lines.length;i++){
            String line=lines[i],trim=line.trim();
            if(trim.startsWith("\u0060\u0060\u0060")){flush(parent,paragraph);StringBuilder code=new StringBuilder();while(++i<lines.length&&!lines[i].trim().startsWith("\u0060\u0060\u0060")){if(code.length()>0)code.append('\n');code.append(lines[i]);}TextView t=text(code,13,WHITE,false);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);t.setPadding(dp(12),dp(12),dp(12),dp(12));t.setBackground(shape(0x40000000,12));add(parent,t);space(parent,10);}
            else if(i+1<lines.length&&line.contains("|")&&separator(lines[i+1])){flush(parent,paragraph);int end=i+2;while(end<lines.length&&lines[end].contains("|")&&!lines[end].trim().isEmpty())end++;table(parent,lines,i,end);i=end-1;}
            else if(trim.matches("#{1,6}\\s+.*")){flush(parent,paragraph);add(parent,rich(trim.replaceFirst("^#{1,6}\\s+",""),19,true));space(parent,8);}
            else if(trim.matches("[-*+]\\s+.*")||trim.matches("\\d+[.)]\\s+.*")){flush(parent,paragraph);add(parent,rich(trim.replaceFirst("^[-*+]\\s+","•  "),16,false));space(parent,3);}
            else if(trim.isEmpty()){flush(parent,paragraph);}
            else if(trim.matches("[-*_]{3,}")){flush(parent,paragraph);View v=new View(a);v.setBackgroundColor(0x30ffffff);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));space(parent,10);}
            else {if(paragraph.length()>0)paragraph.append('\n');paragraph.append(line);}
        }
        flush(parent,paragraph);
    }
    private void flush(LinearLayout p,StringBuilder s){if(s.length()>0){add(p,rich(s.toString(),16,false));space(p,12);s.setLength(0);}}
    static String preview(String s){return s==null?"":s.replaceAll("\\[([^\\]\\n]+)\\]\\(https?://[^\\s)]+\\)","$1").replace("**","").replaceAll("\\s+"," ").trim();}
}
