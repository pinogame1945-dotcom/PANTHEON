package com.pantheon.personal;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.*;
import android.text.style.*;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.*;
import java.util.regex.*;

import static com.pantheon.personal.InboxUi.WHITE;

/** Native, non-HTML rendering of the supported Markdown subset. */
final class ReportMarkdown {
    private final InboxUi ui;
    private final Activity a;
    ReportMarkdown(InboxUi ui) {
        this.ui=ui;
        this.a=ui.a;
    }
    private static final Pattern INLINE=Pattern.compile("\\[([^\\]\\n]+)\\]\\((https?://[^\\s)]+)\\)|(https?://[^\\s<>]+)|\\*\\*([^*\\n]+)\\*\\*|__([^_\\n]+)__|\\x60([^\\x60\\n]+)\\x60|(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)");
    private CharSequence inline(String raw) {
        SpannableStringBuilder out=new SpannableStringBuilder();
        Matcher m=INLINE.matcher(raw);
        int at=0;
        while(m.find()) {
            out.append(raw.substring(at,m.start()));
            int start=out.length();
            String link=null;
            if(m.group(1)!=null) {
                out.append(m.group(1));
                link=m.group(2);
            }
            else if(m.group(3)!=null) {
                out.append(m.group(3));
                link=m.group(3);
            }
            else if(m.group(4)!=null||m.group(5)!=null) {
                out.append(m.group(4)!=null?m.group(4):m.group(5));
                out.setSpan(new StyleSpan(Typeface.BOLD),start,out.length(),33);
            }
            else if(m.group(6)!=null) {
                out.append(m.group(6));
                out.setSpan(new TypefaceSpan("monospace"),start,out.length(),33);
            }
            else {
                out.append(m.group(7));
                out.setSpan(new StyleSpan(Typeface.ITALIC),start,out.length(),33);
            }
            if(link!=null) {
                final String url=link;
                out.setSpan(new ClickableSpan() {
                    public void onClick(View v) {
                        try {
                            Uri u=Uri.parse(url);
                            if(("https".equals(u.getScheme())||"http".equals(u.getScheme()))&&u.getHost()!=null)a.startActivity(new Intent(Intent.ACTION_VIEW,u));
                        } catch(Exception ex) {
                            Toast.makeText(a,"リンクを開けません",Toast.LENGTH_SHORT).show();
                        }
                    }
                },start,out.length(),33);
            }
            at=m.end();
        }
        out.append(raw.substring(at));
        return out;
    }
    private TextView rich(String s,int size,boolean bold) {
        TextView t=ui.text(inline(s),size,WHITE,bold);
        t.setLinkTextColor(0xffa9d7ff);
        t.setTextIsSelectable(true);
        t.setMovementMethod(LinkMovementMethod.getInstance());
        return t;
    }
    private String[] cells(String line) {
        String x=line.trim();
        if(x.startsWith("|"))x=x.substring(1);
        if(x.endsWith("|"))x=x.substring(0,x.length()-1);
        return x.split("\\|",-1);
    }
    private boolean separator(String line) {
        if(!line.contains("|"))return false;
        for(String cell:cells(line))if(!cell.trim().matches(":?-{3,}:?"))return false;
        return true;
    }
    private void table(LinearLayout parent,String[] lines,int start,int end) {
        HorizontalScrollView scroll=new HorizontalScrollView(a);
        LinearLayout grid=ui.col();
        scroll.addView(grid);
        int count=cells(lines[start]).length;
        for(int i=start;i<end;i++) {
            if(i==start+1)continue;
            LinearLayout r=ui.row();
            String[] cols=cells(lines[i]);
            for(int j=0;j<count;j++) {
                TextView t=rich(j<cols.length?cols[j].trim():"",14,i==start);
                t.setPadding(ui.dp(10),ui.dp(8),ui.dp(10),ui.dp(8));
                t.setBackground(ui.shape(i==start?0x24ffffff:0x12ffffff,3));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ui.dp(145),-1);
                p.rightMargin=ui.dp(2);
                r.addView(t,p);
            }
            ui.add(grid,r);
            ui.space(grid,2);
        }
        ui.add(parent,scroll);
        ui.space(parent,10);
    }
    void markdown(LinearLayout parent,String raw) {
        String[] lines=raw.replace("\r\n","\n").split("\n",-1);
        StringBuilder paragraph=new StringBuilder();
        for(int i=0;i<lines.length;i++) {
            String line=lines[i],trim=line.trim();
            if(trim.startsWith("\u0060\u0060\u0060")) {
                flush(parent,paragraph);
                StringBuilder code=new StringBuilder();
                while(++i<lines.length&&!lines[i].trim().startsWith("\u0060\u0060\u0060")) {
                    if(code.length()>0)code.append('\n');
                    code.append(lines[i]);
                }
                TextView t=ui.text(code,13,WHITE,false);
                t.setTypeface(Typeface.MONOSPACE);
                t.setTextIsSelectable(true);
                t.setPadding(ui.dp(12),ui.dp(12),ui.dp(12),ui.dp(12));
                t.setBackground(ui.shape(0x40000000,12));
                ui.add(parent,t);
                ui.space(parent,10);
            }
            else if(i+1<lines.length&&line.contains("|")&&separator(lines[i+1])) {
                flush(parent,paragraph);
                int end=i+2;
                while(end<lines.length&&lines[end].contains("|")&&!lines[end].trim().isEmpty())end++;
                table(parent,lines,i,end);
                i=end-1;
            }
            else if(trim.matches("#{1,6}\\s+.*")) {
                flush(parent,paragraph);
                ui.add(parent,rich(trim.replaceFirst("^#{1,6}\\s+",""),19,true));
                ui.space(parent,8);
            }
            else if(trim.matches("[-*+]\\s+.*")||trim.matches("\\d+[.)]\\s+.*")) {
                flush(parent,paragraph);
                ui.add(parent,rich(trim.replaceFirst("^[-*+]\\s+","•  "),16,false));
                ui.space(parent,3);
            }
            else if(trim.isEmpty()) {
                flush(parent,paragraph);
            }
            else if(trim.matches("[-*_]{3,}")) {
                flush(parent,paragraph);
                View v=new View(a);
                v.setBackgroundColor(0x30ffffff);
                parent.addView(v,new LinearLayout.LayoutParams(-1,ui.dp(1)));
                ui.space(parent,10);
            }
            else {
                if(paragraph.length()>0)paragraph.append('\n');
                paragraph.append(line);
            }
        }
        flush(parent,paragraph);
    }
    private void flush(LinearLayout p,StringBuilder s) {
        if(s.length()>0) {
            ui.add(p,rich(s.toString(),16,false));
            ui.space(p,12);
            s.setLength(0);
        }
    }
}
